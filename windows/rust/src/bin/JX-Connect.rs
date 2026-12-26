#![windows_subsystem = "windows"]
use tao::{
    event::{Event, WindowEvent},
    event_loop::{ControlFlow, EventLoop},
    window::WindowBuilder,
};
fn main() {
    let events = EventLoop::new();
    let window = WindowBuilder::new()
        .with_title("JX Connect")
        .with_inner_size(tao::dpi::LogicalSize::new(1100., 800.))
        .build(&events)
        .unwrap();
    let profile = std::path::PathBuf::from(std::env::var_os("LOCALAPPDATA").unwrap())
        .join("JX Connect/Profile");
    let mut context = wry::WebContext::new(Some(profile));
    let view = wry::WebViewBuilder::new_with_web_context(&mut context)
        .with_initialization_script("window.__jxDesktop=true;")
        .with_url("https://jx3.ir/connect/?desktop=1")
        .with_navigation_handler(|url| {
            url.starts_with("https://jx3.ir/connect/") || url.starts_with("blob:https://jx3.ir/")
        })
        .with_new_window_req_handler(|_, _| wry::NewWindowResponse::Deny)
        .build(&window)
        .unwrap();
    events.run(move |event, _, control| {
        let _keep = (&window, &view, &context);
        *control = ControlFlow::Wait;
        if let Event::WindowEvent {
            event: WindowEvent::CloseRequested,
            ..
        } = event
        {
            *control = ControlFlow::Exit
        }
    });
}
