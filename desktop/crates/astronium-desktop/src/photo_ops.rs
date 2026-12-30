use image::codecs::jpeg::JpegEncoder;
use image::imageops::FilterType;
use image::{DynamicImage, ImageDecoder, ImageReader};
use sha2::{Digest, Sha256};
use std::fs;
use std::path::{Path, PathBuf};

pub const MAX_PHOTO_EDGE: u32 = 1600;

pub fn photos_dir_for_db(db_path: &Path) -> PathBuf {
    db_path
        .parent()
        .unwrap_or_else(|| Path::new("."))
        .join("photos")
}

pub fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    digest.iter().map(|b| format!("{b:02x}")).collect()
}

pub fn valid_hash(hash: &str) -> bool {
    hash.len() == 64 && hash.chars().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase())
}

pub fn photo_path(photos_dir: &Path, hash: &str) -> PathBuf {
    photos_dir.join(format!("{hash}.jpg"))
}

/// Reads a JPG/PNG, applies its EXIF orientation, shrinks it to at most 1600 px
/// on the long edge, re-encodes it as JPEG quality 82 and stores it by SHA-256.
/// Re-encoding the same image yields the same hash, so repeated attaches stay
/// content-addressed.
pub fn import_photo_file(source: &Path, photos_dir: &Path) -> Result<String, String> {
    let reader = ImageReader::open(source)
        .map_err(|e| format!("No se pudo abrir la imagen ({}): {e}", source.display()))?
        .with_guessed_format()
        .map_err(|e| format!("No se pudo abrir la imagen ({}): {e}", source.display()))?;
    let mut decoder = reader
        .into_decoder()
        .map_err(|e| format!("No se pudo decodificar la imagen ({}): {e}", source.display()))?;
    let orientation = decoder
        .orientation()
        .map_err(|e| format!("No se pudo leer la orientación EXIF: {e}"))?;
    let mut image = DynamicImage::from_decoder(decoder)
        .map_err(|e| format!("No se pudo decodificar la imagen ({}): {e}", source.display()))?;
    image.apply_orientation(orientation);
    let (width, height) = (image.width(), image.height());
    if width == 0 || height == 0 {
        return Err("La imagen está vacía.".into());
    }
    let long_edge = width.max(height);
    let resized = if long_edge > MAX_PHOTO_EDGE {
        let scale = MAX_PHOTO_EDGE as f32 / long_edge as f32;
        image.resize(
            ((width as f32 * scale).round() as u32).max(1),
            ((height as f32 * scale).round() as u32).max(1),
            FilterType::Triangle,
        )
    } else {
        image
    };
    let mut jpeg = Vec::new();
    let mut encoder = JpegEncoder::new_with_quality(&mut jpeg, 82);
    encoder
        .encode_image(&resized)
        .map_err(|e| format!("No se pudo comprimir la imagen: {e}"))?;
    let hash = sha256_hex(&jpeg);
    fs::create_dir_all(photos_dir)
        .map_err(|e| format!("No se pudo crear la carpeta de fotos: {e}"))?;
    let path = photo_path(photos_dir, &hash);
    if !path.exists() {
        let temp = path.with_extension("jpg.tmp");
        fs::write(&temp, &jpeg).map_err(|e| format!("No se pudo guardar la foto: {e}"))?;
        fs::rename(&temp, &path).map_err(|e| format!("No se pudo cerrar la foto: {e}"))?;
    }
    Ok(hash)
}

/// Stores bytes received from a peer after checking their content hash.
pub fn save_photo_bytes(
    photos_dir: &Path,
    expected_hash: &str,
    bytes: &[u8],
) -> Result<String, String> {
    if !valid_hash(expected_hash) {
        return Err("El hash de la foto no es válido.".into());
    }
    if bytes.is_empty() {
        return Err("La foto está vacía.".into());
    }
    let actual = sha256_hex(bytes);
    if actual != expected_hash {
        return Err("El contenido de la foto no coincide con su hash.".into());
    }
    fs::create_dir_all(photos_dir)
        .map_err(|e| format!("No se pudo crear la carpeta de fotos: {e}"))?;
    let path = photo_path(photos_dir, expected_hash);
    if !path.exists() {
        let temp = path.with_extension("jpg.tmp");
        fs::write(&temp, bytes).map_err(|e| format!("No se pudo guardar la foto recibida: {e}"))?;
        fs::rename(&temp, &path).map_err(|e| format!("No se pudo cerrar la foto recibida: {e}"))?;
    }
    Ok(actual)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn photos_are_normalized_and_content_addressed() {
        let dir = std::env::current_dir()
            .unwrap()
            .join("target")
            .join(format!("photo-test-{}-{}", std::process::id(), chrono::Local::now().timestamp_micros()));
        fs::create_dir_all(&dir).unwrap();
        let source = dir.join("origen.png");
        let rgb = image::RgbImage::from_fn(32, 24, |x, y| image::Rgb([(x * 7) as u8, (y * 9) as u8, 120]));
        image::DynamicImage::ImageRgb8(rgb).save(&source).unwrap();
        let photos = dir.join("photos");
        let first = import_photo_file(&source, &photos).unwrap();
        let second = import_photo_file(&source, &photos).unwrap();
        assert_eq!(first, second);
        assert!(valid_hash(&first));
        let path = photo_path(&photos, &first);
        let bytes = fs::read(&path).unwrap();
        assert_eq!(sha256_hex(&bytes), first);
        assert!(save_photo_bytes(&photos, &first, &bytes).is_ok());
        assert!(save_photo_bytes(&photos, &"0".repeat(64), &bytes).is_err());
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn exif_orientation_is_baked_into_the_stored_jpeg() {
        use image::GenericImageView;
        let dir = std::env::current_dir()
            .unwrap()
            .join("target")
            .join(format!("exif-test-{}-{}", std::process::id(), chrono::Local::now().timestamp_micros()));
        fs::create_dir_all(&dir).unwrap();
        let source = dir.join("rotada.jpg");
        fs::write(&source, include_bytes!("../tests/fixtures/exif-rotated.jpg")).unwrap();
        let photos = dir.join("photos");
        let hash = import_photo_file(&source, &photos).unwrap();
        let stored = fs::read(photo_path(&photos, &hash)).unwrap();
        let image = image::load_from_memory(&stored).unwrap();
        assert_eq!(image.dimensions(), (20, 40));
        let _ = fs::remove_dir_all(dir);
    }
}
