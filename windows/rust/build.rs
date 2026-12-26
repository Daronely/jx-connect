use std::{env, path::PathBuf, process::Command};
fn main() {
    let out = PathBuf::from(env::var_os("OUT_DIR").unwrap());
    for name in ["JX_APK", "JX_CLIENT"] {
        println!("cargo:rerun-if-env-changed={name}");
        let path = if let Some(file) = env::var_os(name) {
            let file = PathBuf::from(file).canonicalize().unwrap();
            println!("cargo:rerun-if-changed={}", file.display());
            file
        } else {
            let file = out.join(name);
            std::fs::write(&file, []).unwrap();
            file
        };
        println!("cargo:rustc-env={name}={}", path.display());
    }
    if env::var("TARGET").unwrap().ends_with("msvc") {
        println!("cargo:rerun-if-changed=jx.ico");
        println!("cargo:rerun-if-changed=icon.rc");
        let res = out.join("jx.res");
        let rc = env::var_os("RC").unwrap_or_else(|| "rc.exe".into());
        assert!(Command::new(rc)
            .args(["/nologo", "/fo"])
            .arg(&res)
            .arg("icon.rc")
            .status()
            .unwrap()
            .success());
        println!("cargo:rustc-link-arg-bins={}", res.display());
    }
}
