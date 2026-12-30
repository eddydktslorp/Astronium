# Cifrado opcional de copias con contraseña

**Estado:** disponible en escritorio y Android para la exportación manual de copias JSON.

## Qué protege

Las copias automáticas y la exportación JSON normal siguen siendo archivos legibles. La **exportación cifrada** es una acción aparte: el mismo contenido portable (hábitos, registros, diario y fotos incrustadas si existen) se convierte en un sobre `astronium-encrypted-backup`.

Si alguien obtiene el archivo cifrado sin la contraseña, no puede leer el contenido. La contraseña no se guarda en disco ni en preferencias. Sin la contraseña no hay recuperación: Astronium no puede restablecerla.

## Sobre cifrado

El contrato está en [`protocol/v1/encrypted-backup.schema.json`](../protocol/v1/encrypted-backup.schema.json) y hay un ejemplo real en [`protocol/v1/encrypted-backup.example.json`](../protocol/v1/encrypted-backup.example.json).

| Campo | Valor |
| --- | --- |
| `format` | `astronium-encrypted-backup` |
| `version` | `1` |
| `kdf` | `PBKDF2-HMAC-SHA256` |
| `iterations` | `210000` |
| `salt` | base64 estándar de 16 bytes aleatorios |
| `cipher` | `AES-256-GCM` |
| `nonce` | base64 estándar de 12 bytes aleatorios |
| `ciphertext` | base64 estándar de ciphertext + etiqueta GCM de 16 bytes |

La clave de 256 bits se deriva con PBKDF2-HMAC-SHA256 usando una sal aleatoria nueva en cada exportación. El texto plano UTF-8 completo se cifra con AES-256-GCM y la cadena fija de datos autenticados adicionales `astronium-encrypted-backup:v1`; el sobre incluye sal, nonce e iteraciones para que cualquier cliente compatible pueda descifrarlo. El nonce también es aleatorio nuevo en cada exportación.

Al descifrar se validan el formato, la versión, el KDF, el cifrado, las longitudes de sal y nonce, el rango de iteraciones y la etiqueta de autenticación. Una contraseña incorrecta o un archivo alterado producen un error y no se muestra ningún contenido parcial. La contraseña debe tener al menos 8 caracteres para cifrar; no hay medidor de fortaleza ni otra política.

Rust usa las cajas `aes-gcm`, `pbkdf2`, `sha2` y `getrandom`; Android usa las implementaciones estándar de Java (`PBKDF2WithHmacSHA256` y `AES/GCM/NoPadding`). Ambos usan la misma AAD, sal, nonce y formato base64.

## Uso

**Escritorio:** Dispositivos → Respaldos y copias → campo **Contraseña para cifrar o abrir una copia** → **Exportar copia cifrada**. Se guarda en la carpeta de copias como `astronium-backup-AAAAMMDD-HHMMSS-mmm-cifrada.json`. Para importarla, escribe la contraseña en el mismo campo y pulsa **Revisar copia**; la vista previa aparece sólo si la contraseña es correcta.

**Android:** Ajustes → Copias de seguridad → campo **Contraseña para cifrar o abrir una copia** → **Exportar copia cifrada**. El selector guarda el archivo como `astronium-backup-…-cifrada.json`. Para restaurar una copia cifrada, escribe la contraseña y pulsa **Elegir archivo de copia**. Si falta la contraseña, el error pide escribirla.

Las copias automáticas, la exportación JSON normal y los CSV/ZIP **no se cifran** con esta opción. La contraseña no se incluye en ninguna copia ni se sincroniza. El sobre cifrado sí incluye las fotos incrustadas igual que la copia JSON normal.

## Verificación

- **Rust:** pruebas de `backup_crypto`: ida y vuelta, texto plano ausente del sobre, rechazo de contraseña incorrecta, rechazo de ciphertext alterado y contraseña corta. `backup_ops` escribe un sobre cifrado con foto, comprueba que éste no se abre sin contraseña y que la restauración conserva la foto.
- **Android:** `BackupCryptoTest` comprueba ida y vuelta, que el texto legible no aparece en el archivo cifrado, que se rechazan contraseña incorrecta y ciphertext alterado, que se rechaza una contraseña corta y que se descifra un sobre creado por el código Rust (interoperabilidad entre clientes).
- **Esquema:** el sobre de ejemplo se valida con JSON Schema Draft 2020-12; el vector Rust se puede descifrar desde Android con la contraseña de prueba documentada en el test.
- **Interfaz:** `ScreenshotSmokeTest.backupDialogOffersAnEncryptedCopy` abre Ajustes → Copias de seguridad, desplaza hasta la sección de contraseña y comprueba que existe el botón **Exportar copia cifrada**.
- Al cierre de esta ronda: Rust 32 pruebas superadas; Android 31 superadas y 1 `LiveSyncTest` optativa omitida.

## Límites

- Las copias automáticas siguen sin cifrar; no hay todavía una opción para cifrar automáticamente ni un formato de clave gestionada.
- No hay recuperación de contraseña, cambio de contraseña de un archivo ya exportado, ni comprobación de fortaleza más allá del mínimo de 8 caracteres.
- El cifrado de copias es independiente del transporte LAN: la sincronización ya usa HTTPS local con certificado propio y huella fijada.
- Un archivo cifrado sólo se puede importar en una versión que soporte `astronium-encrypted-backup`; las copias JSON legibles antiguas siguen funcionando.
