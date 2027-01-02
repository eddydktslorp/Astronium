//! Enlaces que se muestran en Ajustes, en la sección de apoyo.

pub const KO_FI_URL: &str = "https://ko-fi.com/eddydktslorp";
pub const AUTHOR_PROFILE_URL: &str = "https://github.com/eddydktslorp";
pub const AUTHOR_LABEL: &str = "Por eddydktslorp";
pub const SUPPORT_QR_FILE: &str = "astronium-apoyo-qr.png";

fn write_support_qr_to(folder: &std::path::Path) -> std::io::Result<std::path::PathBuf> {
    std::fs::create_dir_all(folder)?;
    let path = folder.join(SUPPORT_QR_FILE);
    std::fs::write(&path, include_bytes!("../assets/yape-qr.png"))?;
    Ok(path)
}

/// Guarda el QR en Descargas para que pueda usarse fuera de la aplicación.
pub fn save_support_qr() -> Result<std::path::PathBuf, String> {
    let mut folders = Vec::new();
    if let Some(profile) = std::env::var_os("USERPROFILE") {
        folders.push(std::path::PathBuf::from(profile).join("Downloads"));
    }
    if let Some(home) = std::env::var_os("HOME") {
        folders.push(std::path::PathBuf::from(home).join("Downloads"));
    }
    folders.push(std::env::current_dir().unwrap_or_else(|_| std::path::PathBuf::from(".")));
    for folder in folders {
        if let Ok(path) = write_support_qr_to(&folder) {
            return Ok(path);
        }
    }
    Err("No se pudo guardar el QR. Prueba de nuevo.".to_owned())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn support_qr_is_saved_as_an_image() {
        let folder = std::env::temp_dir().join(format!(
            "astronium-qr-test-{}",
            std::process::id()
        ));
        let path = write_support_qr_to(&folder).expect("guardar QR");
        assert_eq!(
            std::fs::read(&path).expect("leer QR"),
            include_bytes!("../assets/yape-qr.png")
        );
        let _ = std::fs::remove_dir_all(folder);
    }
}
