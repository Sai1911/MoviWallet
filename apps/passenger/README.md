# MoviWallet para Android 0.4

La app del pasajero y el lector utilizan la API local. Sigue la [guía de configuración y pruebas](../../docs/sistema-conectado.md) para iniciar PostgreSQL, la API y el panel antes de ingresar.

En Windows, abre esta carpeta en PowerShell con el SDK 36 instalado y un emulador activo. Ejecuta `.\local.ps1 run` para instalar y abrir la billetera. El emulador usa `http://10.0.2.2:3001`. Registra una cuenta ficticia. La versión conectada tiene sus propias cuentas.

Con Android Studio abre esta carpeta y elige el módulo `app` o `reader`. Desde la terminal con el JDK y el SDK configurados, usa `.\gradlew.bat :app:assembleDebug :reader:assembleDebug`.

## Pruebas

- `.\local.ps1 test` ejecuta pruebas unitarias del pasajero y Android Lint.
- `.\local.ps1 ui-test` ejecuta la variante QA en el emulador con la API activa. Crea cuentas ficticias de prueba.
- El recorrido físico requiere dos teléfonos con NFC y biometría fuerte en el pasajero. La guía incluye los pasos para conectar ambos equipos.

El saldo es académico y la revisión de identidad es manual.
