#![windows_subsystem = "windows"]
use std::{
    os::windows::process::CommandExt,
    process::Command,
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc,
    },
};
use tao::{
    event::{Event, WindowEvent},
    event_loop::{ControlFlow, EventLoopBuilder},
    window::WindowBuilder,
};
fn install(mode: String) -> i32 {
    let ps = std::path::PathBuf::from(std::env::var_os("SystemRoot").unwrap())
        .join("System32/WindowsPowerShell/v1.0/powershell.exe");
    let stage = std::env::temp_dir().join(format!(
        "jx-{}-{}",
        std::process::id(),
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    ));
    if std::fs::create_dir(&stage).is_err() {
        return 10;
    }
    let result = (|| {
        for (needed, name, data) in [
            (
                mode == "android" || mode == "both",
                "app.apk",
                &include_bytes!(env!("JX_APK"))[..],
            ),
            (
                mode == "desktop" || mode == "both",
                "client.exe",
                &include_bytes!(env!("JX_CLIENT"))[..],
            ),
        ] {
            if needed {
                if data.is_empty() {
                    return 2;
                }
                if std::fs::write(stage.join(name), data).is_err() {
                    return 10;
                }
            }
        }
        Command::new(ps)
            .creation_flags(0x08000000)
            .args([
                "-NoProfile",
                "-NonInteractive",
                "-Command",
                include_str!("../../install.ps1"),
            ])
            .env("JX_MODE", mode)
            .env("JX_STAGE", &stage)
            .env("JX_INSTALLER", std::env::current_exe().unwrap())
            .output()
            .ok()
            .and_then(|r| r.status.code())
            .unwrap_or(1)
    })();
    let _ = std::fs::remove_dir_all(stage);
    result
}
fn main() {
    let events = EventLoopBuilder::<i32>::with_user_event().build();
    let window = WindowBuilder::new()
        .with_title("JX Setup")
        .with_inner_size(tao::dpi::LogicalSize::new(600., 620.))
        .build(&events)
        .unwrap();
    let proxy = events.create_proxy();
    let busy = Arc::new(AtomicBool::new(false));
    let guard = busy.clone();
    // WebView2 NavigateToString can report a data: URL even though
    // Source later becomes about:blank. Only accept the first embedded
    // document. No second navigation may reach the installer IPC.
    let initial = std::cell::Cell::new(true);
    let removing = std::env::args().nth(1).as_deref() == Some("--remove");
    let view = wry::WebViewBuilder::new()
        .with_initialization_script(if removing {
            "window.removing=true;"
        } else {
            ""
        })
        .with_html(include_str!("../../setup.html"))
        .with_navigation_handler(move |_| initial.replace(false))
        .with_new_window_req_handler(|_, _| wry::NewWindowResponse::Deny)
        .with_ipc_handler(move |request| {
            let mode = request.into_body();
            if !matches!(
                mode.as_str(),
                "both" | "desktop" | "android" | "usb" | "remove"
            ) || guard.swap(true, Ordering::SeqCst)
            {
                return;
            }
            let tx = proxy.clone();
            std::thread::spawn(move || {
                let _ = tx.send_event(install(mode));
            });
        })
        .build(&window)
        .unwrap();
    events.run(move |event, _, control| {
        let _keep = &window;
        *control = ControlFlow::Wait;
        match event {
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } if !busy.load(Ordering::SeqCst) => *control = ControlFlow::Exit,
            Event::UserEvent(code) => {
                busy.store(false, Ordering::SeqCst);
                let _ = view.evaluate_script(&format!("done({code})"));
            }
            _ => (),
        }
    });
}
