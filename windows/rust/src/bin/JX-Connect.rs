#![windows_subsystem = "windows"]
use mdns_sd::{ServiceDaemon, ServiceEvent};
use serde_json::{json, Value};
use std::{
    net::Ipv4Addr,
    time::{Duration, Instant},
};
use tao::{
    event::{Event, WindowEvent},
    event_loop::{ControlFlow, EventLoopBuilder},
    platform::windows::WindowExtWindows,
    window::WindowBuilder,
};
use windows::{
    core::{w, HSTRING},
    Win32::{
        Foundation::{HWND, LPARAM, WPARAM},
        UI::WindowsAndMessaging::*,
    },
    UI::Notifications::{
        Management::{UserNotificationListener, UserNotificationListenerAccessStatus},
        NotificationKinds,
    },
};

enum Action {
    Ask(String),
    Found(Ipv4Addr),
    Notices(Value),
}

fn discover(send: tao::event_loop::EventLoopProxy<Action>) {
    let Ok(service) = ServiceDaemon::new() else {
        return;
    };
    let Ok(events) = service.browse("_https._tcp.local.") else {
        return;
    };
    let start = Instant::now();
    let mut seen = std::collections::HashSet::new();
    while start.elapsed() < Duration::from_secs(6) {
        if let Ok(ServiceEvent::ServiceResolved(info)) =
            events.recv_timeout(Duration::from_millis(350))
        {
            if info.get_port() != 43871 || !info.get_hostname().starts_with("jx-") {
                continue;
            }
            for ip in info.get_addresses_v4() {
                if ip.is_private() && seen.len() < 12 && seen.insert(*ip) {
                    let _ = send.send_event(Action::Found(*ip));
                }
            }
        }
    }
    let _ = service.shutdown();
}

fn notices(listener: UserNotificationListener) -> windows::core::Result<Value> {
    if listener.GetAccessStatus()? != UserNotificationListenerAccessStatus::Allowed {
        return Ok(Value::Null);
    }
    let mut rows = Vec::new();
    for n in listener
        .GetNotificationsAsync(NotificationKinds::Toast)?
        .get()?
        .into_iter()
        .take(30)
    {
        let Ok(app) = n
            .AppInfo()
            .and_then(|a| a.DisplayInfo())
            .and_then(|a| a.DisplayName())
        else {
            continue;
        };
        let Ok(bindings) = n
            .Notification()
            .and_then(|o| o.Visual())
            .and_then(|v| v.Bindings())
        else {
            continue;
        };
        if let Ok(texts) = bindings.GetAt(0).and_then(|b| b.GetTextElements()) {
            let body = texts
                .into_iter()
                .take(4)
                .filter_map(|t| t.Text().ok())
                .map(|s| s.to_string())
                .collect::<Vec<_>>()
                .join("\n");
            if !body.is_empty() {
                rows.push(json!([
                    app.to_string(),
                    body.chars().take(300).collect::<String>()
                ]));
            }
        }
    }
    Ok(Value::Array(rows))
}
fn consent(hwnd: HWND, message: &str) -> bool {
    unsafe {
        MessageBoxW(
            Some(hwnd),
            &HSTRING::from(message),
            w!("JX Connect"),
            MB_YESNO | MB_ICONQUESTION | MB_DEFBUTTON2,
        ) == IDYES
    }
}
fn main() {
    let events = EventLoopBuilder::<Action>::with_user_event().build();
    let proxy = events.create_proxy();
    let window = WindowBuilder::new()
        .with_title("JX Connect")
        .with_inner_size(tao::dpi::LogicalSize::new(1100., 800.))
        .build(&events)
        .unwrap();
    let dir =
        std::path::PathBuf::from(std::env::var_os("LOCALAPPDATA").unwrap()).join("JX Connect");
    let ip = std::fs::read_to_string(dir.join("usb-ip.txt"))
        .ok()
        .and_then(|s| s.parse::<Ipv4Addr>().ok())
        .filter(|ip| ip.is_private())
        .map(|ip| ip.to_string())
        .unwrap_or_default();
    let mut context = wry::WebContext::new(Some(dir.join("Profile")));
    let tx = proxy.clone();
    let view = wry::WebViewBuilder::new_with_web_context(&mut context)
        .with_initialization_script(&format!("window.__jxDesktop=true;window.__jxUSB='{ip}';"))
        .with_url("https://jx3.ir/connect/?desktop=1")
        .with_navigation_handler(|url| url.starts_with("https://jx3.ir/connect/"))
        .with_new_window_req_handler(|_, _| wry::NewWindowResponse::Deny)
        .with_ipc_handler(move |request| {
            if request
                .uri()
                .to_string()
                .starts_with("https://jx3.ir/connect/")
                && request.body().len() < 24
            {
                let _ = tx.send_event(Action::Ask(request.into_body()));
            }
        })
        .build(&window)
        .unwrap();
    let mut last_scan = None;
    let mut last_command = Instant::now();
    let mut control_until = Instant::now();
    events.run(move|event,_,control|{
        let _keep=&context;
        let hw=HWND(window.hwnd() as _);
        let emit=|topic:&str,val:Value|{
            let _=view.evaluate_script(&format!("window.jxNative?.('{topic}',{val});"));
        };
        *control=ControlFlow::Wait;
        match event {
            Event::WindowEvent{event:WindowEvent::CloseRequested,..}=>*control=ControlFlow::Exit,
            Event::UserEvent(Action::Found(ip))=>emit("address",json!(ip.to_string())),
            Event::UserEvent(Action::Notices(list))=>emit("notices",list),
            Event::UserEvent(Action::Ask(msg))=>match msg.as_str(){
                "discover"=>{
                    let now=Instant::now();
                    if last_scan.is_none_or(|t|now.duration_since(t)>=Duration::from_secs(6)){
                        last_scan=Some(now);
                        let tx=proxy.clone();std::thread::spawn(move||discover(tx));
                    }
                }
                "notices"=>{
                    let tx=proxy.clone();
                    if consent(hw,"متن ۳۰ اعلان اخیر ویندوز ممکن است شامل اطلاعات خصوصی باشد. یک نسخه برای آیفون متصل ارسال شود؟"){
                        if let Ok(listener)=UserNotificationListener::Current(){
                            if let Ok(task)=listener.RequestAccessAsync(){
                                std::thread::spawn(move||{
                                    let val=task.get().and_then(|_|notices(listener)).unwrap_or(Value::Null);
                                    let _=tx.send_event(Action::Notices(val));
                                });
                                return;
                            }
                        }
                    }
                    emit("notices",Value::Null);
                }
                "allow-media"=>{
                    let ok=consent(hw,"آیفون برای دو دقیقه اجازهٔ تغییر صدای ویندوز و پخش یا توقف رسانه را داشته باشد؟");
                    control_until=Instant::now()+Duration::from_secs(if ok{120}else{0});
                    emit("media",json!(ok));
                }
                "stop-media"=>control_until=Instant::now(),
                "up"|"down"|"pause"|"mute" if Instant::now()<control_until && last_command.elapsed()>Duration::from_millis(180)=>{
                    let code=match msg.as_str(){"up"=>10,"down"=>9,"mute"=>8,_=>14};
                    last_command=Instant::now();
                    unsafe{let _=PostMessageW(Some(hw),WM_APPCOMMAND,WPARAM(window.hwnd() as usize),LPARAM(code<<16));}
                }
                _=>()
            },
            _=>()
        }
    });
}
