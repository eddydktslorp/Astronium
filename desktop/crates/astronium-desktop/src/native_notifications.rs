//! Native Windows reminder notification through a notification-area balloon.
//!
//! The portable executable has no MSIX package identity, so Windows rejects
//! WinRT toasts with HRESULT 0x80073D54. `Shell_NotifyIconW` with `NIF_INFO`
//! is the classic Win32 route and does not need package registration. The
//! in-window alert remains available on every platform and stays the source
//! of truth for acting on a reminder.

/// Copy a Rust string into a fixed Win32 UTF-16 buffer, always NUL-terminated.
/// The returned buffer always has exactly `capacity` elements.
fn wide_text(text: &str, capacity: usize) -> Vec<u16> {
    debug_assert!(capacity > 0);
    let mut out = Vec::with_capacity(capacity);
    for character in text.chars() {
        let mut units = [0u16; 2];
        let encoded = character.encode_utf16(&mut units);
        // Keep one cell for the terminating NUL.
        if out.len() + encoded.len() >= capacity {
            break;
        }
        out.extend_from_slice(encoded);
    }
    out.resize(capacity, 0);
    out
}

#[cfg(windows)]
mod platform {
    use super::wide_text;
    use std::mem::size_of;
    use std::ptr::{null, null_mut};
    use std::sync::atomic::{AtomicIsize, Ordering};
    use windows_sys::Win32::Foundation::HWND;
    use windows_sys::Win32::UI::Shell::{
        Shell_NotifyIconW, NIF_ICON, NIF_INFO, NIF_MESSAGE, NIF_TIP, NIIF_INFO,
        NIIF_RESPECT_QUIET_TIME, NIM_ADD, NIM_DELETE, NIM_MODIFY, NOTIFYICONDATAW,
    };
    use windows_sys::Win32::UI::WindowsAndMessaging::{FindWindowW, LoadIconW, IDI_APPLICATION};

    static TRAY_HWND: AtomicIsize = AtomicIsize::new(0);

    fn fill(target: &mut [u16], text: &str) {
        let encoded = wide_text(text, target.len());
        target.copy_from_slice(&encoded);
    }

    pub fn show(title: &str, body: &str) -> bool {
        unsafe {
            let mut hwnd = TRAY_HWND.load(Ordering::Relaxed) as HWND;
            if hwnd.is_null() {
                let window_title = wide_text("Astronium", 64);
                hwnd = FindWindowW(null(), window_title.as_ptr());
                if hwnd.is_null() {
                    eprintln!(
                        "[notificación nativa] no se encontró la ventana: {}",
                        std::io::Error::last_os_error()
                    );
                    return false;
                }
                let mut icon = NOTIFYICONDATAW::default();
                icon.cbSize = size_of::<NOTIFYICONDATAW>() as u32;
                icon.hWnd = hwnd;
                icon.uID = 1;
                icon.uFlags = NIF_ICON | NIF_TIP | NIF_MESSAGE;
                icon.uCallbackMessage = 0x8000 + 1;
                icon.hIcon = LoadIconW(null_mut(), IDI_APPLICATION);
                fill(&mut icon.szTip, "Astronium · recordatorios");
                if Shell_NotifyIconW(NIM_ADD, &icon) == 0 {
                    eprintln!(
                        "[notificación nativa] Windows rechazó el icono: {}",
                        std::io::Error::last_os_error()
                    );
                    return false;
                }
                TRAY_HWND.store(hwnd as isize, Ordering::Relaxed);
            }

            let mut notification = NOTIFYICONDATAW::default();
            notification.cbSize = size_of::<NOTIFYICONDATAW>() as u32;
            notification.hWnd = hwnd;
            notification.uID = 1;
            notification.uFlags = NIF_INFO;
            fill(&mut notification.szInfoTitle, title);
            fill(&mut notification.szInfo, body);
            notification.dwInfoFlags = NIIF_INFO | NIIF_RESPECT_QUIET_TIME;
            notification.Anonymous.uTimeout = 10_000;
            Shell_NotifyIconW(NIM_MODIFY, &notification) != 0
        }
    }

    pub fn shutdown() {
        let hwnd = TRAY_HWND.swap(0, Ordering::Relaxed) as HWND;
        if hwnd.is_null() {
            return;
        }
        let mut icon = NOTIFYICONDATAW::default();
        icon.cbSize = size_of::<NOTIFYICONDATAW>() as u32;
        icon.hWnd = hwnd;
        icon.uID = 1;
        unsafe {
            Shell_NotifyIconW(NIM_DELETE, &icon);
        }
    }
}

#[cfg(not(windows))]
mod platform {
    pub fn show(_title: &str, _body: &str) -> bool {
        false
    }

    pub fn shutdown() {}
}

/// Show a notification in the Windows notification area. Returns `false` on
/// non-Windows targets or when the shell refuses the notification icon.
pub fn show(title: &str, body: &str) -> bool {
    platform::show(title, body)
}

/// Remove the notification-area icon during a clean application shutdown.
pub fn shutdown() {
    platform::shutdown();
}

#[cfg(test)]
mod tests {
    use super::wide_text;

    #[test]
    fn wide_text_is_nul_terminated_and_fits() {
        let text = wide_text(&"recordatorio ".repeat(100), 64);
        assert_eq!(text.len(), 64);
        assert_eq!(text[63], 0);
        assert!(!text[..63].contains(&0));
        assert_eq!(wide_text("Astronium", 32).len(), 32);
    }

    #[test]
    fn wide_text_does_not_split_a_surrogate_pair() {
        let text = wide_text("aaa😀", 5);
        // Four cells remain before the NUL, so the two-cell emoji is omitted
        // instead of leaving half of a surrogate pair in the Win32 buffer.
        assert_eq!(text, vec![b'a' as u16, b'a' as u16, b'a' as u16, 0, 0]);
    }

}
