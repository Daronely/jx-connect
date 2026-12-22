package org.jxconnect;

import android.content.Context;
import android.net.wifi.WifiManager;
import java.net.InetAddress;
import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;

/** Advertise only a randomly named HTTPS endpoint. No user or message metadata. */
final class LocalDiscovery {
    private final java.util.concurrent.ExecutorService worker =
        java.util.concurrent.Executors.newSingleThreadExecutor();
    private JmDNS dns;
    private WifiManager.MulticastLock lock;

    void start(Context context, InboxHost host) {
        worker.execute(() -> {
            try {
                WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
                lock = wifi.createMulticastLock("jx-local");
                lock.acquire();
                String name = host.getLocalName().replace(".local", "");
                dns = JmDNS.create(InetAddress.getByName(host.getIp()), name);
                dns.registerService(ServiceInfo.create("_https._tcp.local.", name, host.getListeningPort(), "path=/ping"));
            } catch (Exception | LinkageError unavailable) {
                close();
            }
        });
    }
    private void close() {
        try { if (dns != null) dns.close(); } catch (Exception ignored) {}
        dns = null;
        if (lock != null && lock.isHeld()) lock.release();
        lock = null;
    }
    void stop() { worker.execute(this::close); }
    void destroy() { stop(); worker.shutdown(); }
}
