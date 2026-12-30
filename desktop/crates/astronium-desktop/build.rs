fn main() {
    println!("cargo:rerun-if-changed=assets/astronium.ico");
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() != Ok("windows") {
        return;
    }
    let mut resource = winresource::WindowsResource::new();
    resource.set_icon("assets/astronium.ico");
    resource.set("ProductName", "Astronium");
    resource.set("FileDescription", "Astronium: hábitos y diario local");
    resource.set("OriginalFilename", "astronium-desktop.exe");
    resource.set("ProductVersion", "1.0.0.0");
    resource.set("FileVersion", "1.0.0.0");
    resource.set("LegalCopyright", "Copyright (c) 2026 eddydktslorp");
    resource
        .compile()
        .expect("no se pudieron compilar los recursos de Windows");
}
