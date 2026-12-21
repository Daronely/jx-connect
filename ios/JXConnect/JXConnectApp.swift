import SwiftUI
import CryptoKit
import Network
import AVFoundation
import UserNotifications

@main struct JXConnectApp: App {
    @StateObject private var model = ConnectionModel()
    var body: some Scene { WindowGroup { ContentView().environmentObject(model) } }
}

struct PairingQR: Decodable {
    let version: Int
    let host: String
    let port: UInt16
    let publicKey: String
    let name: String
}

final class ConnectionModel: ObservableObject {
    @Published var status = "Idle"
    @Published var code = ""
    @Published var messages: [String] = []
    @Published var connected = false
    @Published var deviceName = UIDevice.current.name
    private var connection: NWConnection?
    private var key: SymmetricKey?
    private var localConfirmed = false
    private var remoteConfirmed = false
    private let queue = DispatchQueue(label: "org.jxconnect.transport")
    private let aad = Data("JXConnect-v1".utf8)
    private var pending: Data = Data()
    init() { UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in } }

    func connect(qr text: String) {
        guard let data = text.data(using: .utf8), let qr = try? JSONDecoder().decode(PairingQR.self, from: data), qr.version == 1,
              let server = Data(base64Encoded: qr.publicKey), server.count == 65,
              let port = NWEndpoint.Port(rawValue: qr.port) else { status = "Invalid or unsupported QR"; return }
        disconnect()
        status = "Connecting to \(qr.name)…"
        let privateKey = P256.KeyAgreement.PrivateKey()
        let client = privateKey.publicKey.x963Representation
        guard let remote = try? P256.KeyAgreement.PublicKey(x963Representation: server),
              let secret = try? privateKey.sharedSecretFromKeyAgreement(with: remote) else { status = "Invalid pairing key"; return }
        let salt = Data(SHA256.hash(data: server + client))
        let material = secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: salt, sharedInfo: aad, outputByteCount: 64)
        let bytes = material.withUnsafeBytes { Data($0) }
        key = SymmetricKey(data: bytes.prefix(32))
        let n = bytes[32..<36].reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
        code = String(format: "%06d", n % 1_000_000)
        let conn = NWConnection(host: NWEndpoint.Host(qr.host), port: port, using: .tcp)
        connection = conn
        conn.stateUpdateHandler = { [weak self] state in
            DispatchQueue.main.async {
                switch state {
                case .failed(let error): self?.status = "Connection failed: \(error.localizedDescription)"; self?.disconnect()
                case .cancelled: self?.status = "Disconnected"; self?.connected = false
                default: break
                }
            }
        }
        conn.start(queue: queue)
        let hello: [String: Any] = ["type":"hello", "version":1, "publicKey":client.base64EncodedString()]
        sendRaw(hello)
        status = "Compare code on both devices"
        receiveLoop()
    }
    func confirm() {
        guard connection != nil, !localConfirmed else { return }
        localConfirmed = true
        sendRaw(["type":"ready"])
        updateReady()
    }
    private func updateReady() {
        if localConfirmed && remoteConfirmed { connected = true; status = "Connected" }
    }
    func send(_ type: String, text: String = "", id: String = UUID().uuidString) {
        guard connected, let key = key else { return }
        let packet: [String: Any] = ["version":1,"type":type,"id":id,"name":deviceName,"text":text]
        guard let plain = try? JSONSerialization.data(withJSONObject: packet),
              let nonce = try? AES.GCM.Nonce(),
              let sealed = try? AES.GCM.seal(plain, using: key, nonce: nonce, authenticating: aad) else { status = "Encryption failed"; return }
        sendRaw(["type":"sealed","nonce":Data(nonce).base64EncodedString(),"ciphertext":(sealed.ciphertext + sealed.tag).base64EncodedString()])
        if type == "message" { messages.append("You: \(text)") }
    }
    private func sendRaw(_ object: [String: Any]) {
        guard let conn = connection, let bytes = try? JSONSerialization.data(withJSONObject: object), bytes.count <= 65536 else { return }
        var size = UInt32(bytes.count).bigEndian
        let frame = withUnsafeBytes(of: &size) { Data($0) } + bytes
        conn.send(content: frame, completion: .contentProcessed { [weak self] error in
            if let error = error { DispatchQueue.main.async { self?.status = "Send failed: \(error.localizedDescription)" } }
        })
    }
    private func receiveLoop() {
        guard let conn = connection else { return }
        conn.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, done, error in
            guard let self = self else { return }
            if let data = data { self.pending.append(data) }
            while self.pending.count >= 4 {
                let size = self.pending.prefix(4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
                if size == 0 || size > 65536 { DispatchQueue.main.async { self.status = "Invalid frame"; self.disconnect() }; return }
                if self.pending.count < Int(size) + 4 { break }
                let body = self.pending.subdata(in: 4..<(Int(size) + 4))
                self.pending.removeSubrange(0..<(Int(size) + 4))
                DispatchQueue.main.async { self.handle(body) }
            }
            if done || error != nil { DispatchQueue.main.async { self.status = "Disconnected"; self.disconnect() } }
            else { self.receiveLoop() }
        }
    }
    private func handle(_ data: Data) {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any], let type = obj["type"] as? String else { status = "Invalid packet"; disconnect(); return }
        if !remoteConfirmed {
            guard type == "ready" else { status = "Unexpected packet"; disconnect(); return }
            remoteConfirmed = true; updateReady(); return
        }
        guard connected, type == "sealed", let key = key,
              let nonceText = obj["nonce"] as? String, let nonceData = Data(base64Encoded: nonceText), nonceData.count == 12,
              let nonce = try? AES.GCM.Nonce(data: nonceData),
              let encoded = obj["ciphertext"] as? String, let encrypted = Data(base64Encoded: encoded), encrypted.count >= 16,
              let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: encrypted.dropLast(16), tag: encrypted.suffix(16)),
              let plain = try? AES.GCM.open(box, using: key, authenticating: aad),
              let packet = try? JSONSerialization.jsonObject(with: plain) as? [String: Any], packet["version"] as? Int == 1,
              let packetType = packet["type"] as? String, let id = packet["id"] as? String else { status = "Authentication failed"; disconnect(); return }
        switch packetType {
        case "message": messages.append("Android: \(packet["text"] as? String ?? "")")
        case "ping": send("pong", id: id)
        case "pong": messages.append("Ping reply received")
        case "notification":
            guard let category = packet["category"] as? String, ["call", "message"].contains(category) else { status = "Invalid notification"; disconnect(); return }
            let title = String((packet["title"] as? String ?? "").prefix(128))
            let body = String((packet["text"] as? String ?? "").prefix(4096))
            messages.append("\(category == "call" ? "Call" : "Message"): \(title) — \(body)")
            let content = UNMutableNotificationContent()
            content.title = category == "call" ? "Android call: \(title)" : "Android message: \(title)"
            content.body = body
            content.sound = .default
            UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: content, trigger: nil))
        default: status = "Unsupported packet"; disconnect()
        }
    }
    func disconnect() {
        connection?.cancel(); connection = nil; key = nil; code = ""; connected = false
        localConfirmed = false; remoteConfirmed = false; pending.removeAll()
    }
}

struct ContentView: View {
    @EnvironmentObject var model: ConnectionModel
    @State private var scanning = false
    @State private var draft = ""
    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Android ↔ iPhone · Local Wi-Fi").foregroundColor(.secondary)
                    VStack(alignment: .leading, spacing: 14) {
                        Text("THIS DEVICE").font(.caption).foregroundColor(.teal)
                        TextField("Device name", text: $model.deviceName).textFieldStyle(.roundedBorder)
                        Text(model.status).font(.headline)
                        HStack {
                            Button("Scan Android QR") { scanning = true }.buttonStyle(.borderedProminent)
                            Button("Disconnect") { model.disconnect() }.buttonStyle(.bordered)
                        }
                    }.padding().frame(maxWidth: .infinity, alignment: .leading).background(.thinMaterial, in: RoundedRectangle(cornerRadius: 20))
                    if !model.code.isEmpty && !model.connected {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Compare on both devices").font(.headline)
                            Text(model.code).font(.system(size: 36, weight: .bold, design: .monospaced))
                            Button("Codes match") { model.confirm() }.buttonStyle(.borderedProminent)
                        }.padding().frame(maxWidth: .infinity, alignment: .leading).background(.thinMaterial, in: RoundedRectangle(cornerRadius: 20))
                    }
                    HStack { Button("Ping") { model.send("ping") }.disabled(!model.connected); Text(model.connected ? "Encrypted session active" : "Awaiting connection").foregroundColor(.secondary) }
                    HStack { TextField("Test message", text: $draft).textFieldStyle(.roundedBorder); Button("Send") { model.send("message", text: draft); draft = "" }.disabled(!model.connected || draft.isEmpty) }
                    ForEach(Array(model.messages.enumerated()), id: \.offset) { _, message in Text(message).frame(maxWidth: .infinity, alignment: .leading).padding().background(.thinMaterial, in: RoundedRectangle(cornerRadius: 14)) }
                }.padding()
            }.navigationTitle("JX Connect").sheet(isPresented: $scanning) { QRScanner { value in scanning = false; model.connect(qr: value) } }
        }.tint(.teal)
    }
}

struct QRScanner: UIViewControllerRepresentable {
    let onCode: (String) -> Void
    func makeUIViewController(context: Context) -> ScannerController { let controller = ScannerController(); controller.onCode = onCode; return controller }
    func updateUIViewController(_ uiViewController: ScannerController, context: Context) {}
}
final class ScannerController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onCode: ((String) -> Void)?
    private let capture = AVCaptureSession()
    private var found = false
    override func viewDidLoad() {
        super.viewDidLoad(); view.backgroundColor = .black
        AVCaptureDevice.requestAccess(for: .video) { granted in
            guard granted else { return }
            DispatchQueue.main.async {
                guard let device = AVCaptureDevice.default(for: .video), let input = try? AVCaptureDeviceInput(device: device), self.capture.canAddInput(input) else { return }
                self.capture.addInput(input)
                let output = AVCaptureMetadataOutput(); guard self.capture.canAddOutput(output) else { return }
                self.capture.addOutput(output); output.setMetadataObjectsDelegate(self, queue: .main); output.metadataObjectTypes = [.qr]
                let layer = AVCaptureVideoPreviewLayer(session: self.capture); layer.videoGravity = .resizeAspectFill; layer.frame = self.view.bounds; self.view.layer.addSublayer(layer)
                DispatchQueue.global(qos: .userInitiated).async { self.capture.startRunning() }
            }
        }
    }
    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard !found, let code = (metadataObjects.first as? AVMetadataMachineReadableCodeObject)?.stringValue else { return }
        found = true; capture.stopRunning(); onCode?(code)
    }
    override func viewDidDisappear(_ animated: Bool) { super.viewDidDisappear(animated); if capture.isRunning { capture.stopRunning() } }
}
