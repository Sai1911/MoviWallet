# MoviWallet conectado — laboratorio local

Actualizado el 13 de diciembre de 2026. El inicio de MoviWallet abre directamente la billetera del servidor. Las cuentas y datos del prototipo anterior se conservan separados para regresión; no se migra saldo entre ellos.

## Qué está implementado

- Tarjeta accesible: bajo de S/ 0 a S/ 4.99 (rojo, ×, una barra), medio de S/ 5 a S/ 9.99 (ámbar, −, dos barras), óptimo desde S/ 10 (verde, ✓, tres barras). Siempre muestra el nombre del estado y el importe; no depende solo del color. Los umbrales orientan sobre el saldo, no autorizan ni impiden viajes.
- Inicio directo en la billetera conectada. Los selectores de éxito/rechazo/timeout quedan fuera del recorrido normal; esos casos se reproducen con las pruebas de API. Las limitaciones de esta instalación se consultan en **Información del servicio**.
- API NestJS, PostgreSQL persistente en Docker, registro y sesión con contraseñas scrypt; tokens aleatorios almacenados como hash en servidor, vigencia de ocho horas y cierre de sesión.
- Roles pasajero, lector y administrador comprobados en servidor. Operador A/B asignado a la cuenta lectora.
- Solicitudes de identidad, escolar, instituto, universitario, PNP y CONADIS con estados pendiente, aprobado, rechazado, revocado o vencido. Solo el administrador aprueba; el usuario no puede autoasignarse beneficios. Motivos, fechas y auditoría.
- Recargas simuladas aprobadas, rechazadas o con respuesta perdida. Clave de idempotencia y bloqueo transaccional por billetera para evitar abonos y cobros duplicados.
- Cobro calculado en servidor, saldo, historial y comprobantes. Una credencial revocada o identidad vencida impide nuevos cobros.
- App pasajero: sesión cifrada mediante Android Keystore, clave privada EC P-256 no exportada y autorización biométrica fuerte de 30 segundos. Servicio HCE para firmar un desafío de un solo uso.
- App lector: desafío del servidor, intercambio NFC ISO-DEP/APDU, envío de firma y recuperación de cobro pendiente con la misma clave después de un error de red.
- Panel Next.js: revisar solicitudes, ver movimientos, revocar credenciales y consultar auditoría.

**Verificación con padrones locales.** Al recibir una solicitud, la API consulta las tablas `padron_identidad`, `padron_estudiantes`, `padron_pnp` y `padron_conadis` (cumplen el papel de RENIEC, SUNEDU/MINEDU, PNP y CONADIS) y aprueba o rechaza al instante. Si la persona no figura, la solicitud queda para el administrador. No hay conexión con los sistemas oficiales de esas entidades. No se procesa dinero real. La biometría confirma que alguien pudo autenticarse en el teléfono; no demuestra que su identidad civil coincida con el DNI declarado. No se guardan huellas ni imágenes faciales.

## Iniciar la computadora

Requisitos: Node.js 22, Docker Desktop activo, Android Studio con SDK 36 y Java 17 o superior compatible con Gradle. Abrir PowerShell en la raíz del repositorio:

```powershell
.\scripts\setup-local.ps1
```

El script genera `.env` (contraseña aleatoria para la base de datos y las contraseñas fijas de la [guía rápida](guia-rapida.md)) si todavía no existe, inicia PostgreSQL, instala las dependencias del lockfile y compila API/panel. Mantén `.env` privado. Las cuentas se crean la primera vez que arranca la API; las contraseñas de administración y lectores se vuelven a aplicar desde `.env` en cada arranque.

Después mantener abiertas dos terminales:

Como alternativa, `.\scripts\start-local.ps1` inicia ambos servicios en segundo plano y guarda sus registros en `.local`.

```powershell
# Terminal 1
npm run api
# Terminal 2
npm run admin
```

- Panel: http://localhost:3000 (usar `localhost`, como el origen CORS configurado).
- Salud del servidor: http://localhost:3001/api/v1/health.
- Base de datos: puerto local 54329, volumen Docker persistente. No ejecutar `docker compose down -v` si quieres conservar los datos.
- Cuenta administradora: `ADMIN_EMAIL` y `ADMIN_PASSWORD` del archivo `.env`.
- Lector A: `lector.a@moviwallet.test`, contraseña `READER_A_PASSWORD`.
- Lector B: `lector.b@moviwallet.test`, contraseña `READER_B_PASSWORD`.

Las contraseñas fijas y los pasajeros listos para presentar están en la [guía rápida](guia-rapida.md). También puedes registrar una cuenta nueva con contraseña de al menos 12 caracteres. Las cuentas de la demo visual no sirven para iniciar sesión en el servidor.

## Compilar e instalar las dos apps

Abrir `apps/passenger` en Android Studio: contiene módulos `app` y `reader`. Por terminal, establecer las rutas correspondientes a tu instalación:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio2\jbr'
$env:ANDROID_HOME='C:\Users\saial\AppData\Local\Android\Sdk'
cd apps\passenger
.\gradlew.bat :app:assembleDebug :reader:assembleDebug
```

APK pasajero: `apps/passenger/app/build/outputs/apk/debug/app-debug.apk`.
APK lector: `apps/reader/build/outputs/apk/debug/reader-debug.apk`.

Instalar pasajero en un teléfono con NFC/HCE y biometría fuerte configurada. Instalar lector en el segundo teléfono con NFC. Android 8 o superior; la disponibilidad de HCE y biometría debe comprobarse en cada modelo. Las compilaciones debug permiten HTTP para esta red local; release no permite tráfico en claro.

Para conectar ambos teléfonos a la PC:

1. Conectar por USB, habilitar depuración USB y aceptar la autorización de la computadora.
2. Ejecutar `adb devices` usando el ejecutable de `platform-tools` del SDK.
3. Para cada serial: `adb -s SERIAL reverse tcp:3001 tcp:3001`.
4. En ambas apps usar servidor `http://127.0.0.1:3001`. Mantener los cables conectados; el intercambio entre los teléfonos sigue siendo NFC.
5. Alternativa por Wi-Fi: ambos en la misma red privada, URL `http://IP-DE-LA-PC:3001`; permitir el servidor en el firewall de esa red si Windows lo solicita. El emulador utiliza `http://10.0.2.2:3001`.

## Demostración completa con dos teléfonos

1. Abrir MoviWallet. Registrar una cuenta ficticia con DNI de ocho dígitos. No usar datos personales reales.
2. En **Identidad**, elegir IDENTITY e ingresar una referencia y evidencia ficticia de al menos diez caracteres. Enviar la solicitud.
3. En la PC iniciar sesión en el panel como administrador. Revisar la solicitud, indicar motivo y vigencia futura, aprobar. En el pasajero pulsar **Actualizar**.
4. Opcional: solicitar universitario, PNP o CONADIS; aprobar desde el panel y actualizar el pasajero. El perfil solo cambia después de la aprobación vigente.
5. Para el ejemplo normal, mantener perfil NORMAL y recargar S/ 10 en **Billetera**. Comprobar saldo e historial.
6. En **Pase**, pulsar **Vincular este dispositivo**. Requiere identidad aprobada y bloqueo seguro configurado. Vincular una nueva credencial revoca las anteriores del mismo usuario.
7. En el segundo teléfono ingresar como lector A. Pulsar **Preparar viaje NFC**.
8. En el pasajero pulsar **Autorizar pase con biometría**, autenticar con huella/biometría fuerte y mantener esa pantalla abierta. Acercar las zonas NFC de ambos teléfonos antes de 30 segundos.
9. El lector debe mostrar viaje aprobado, cobro S/ 2.00 y saldo S/ 8.00. Actualizar el pasajero y abrir el comprobante en el historial.
10. Cerrar la sesión del lector, ingresar como lector B y repetir preparación + biometría + aproximación. Dentro de 120 minutos corresponde S/ 2.00 (base S/ 2.50 menos S/ 0.50), saldo final S/ 6.00.
11. Con perfil universitario aprobado: desde S/ 10, A cobra S/ 1 y el transbordo a B S/ 0.75; saldo final S/ 8.25. Usar otra cuenta para no mezclar ventanas anteriores. PNP/CONADIS son perfiles de pase libre del laboratorio y generan comprobante de importe cero.
12. Mostrar en el panel los movimientos y la auditoría. Revocar una credencial y comprobar que ya no acepta un nuevo viaje.

La ventana dura menos de 120 minutos desde el viaje que la inicia. Solo se descuenta una vez al cambiar de operador; un nuevo desafío del mismo operador dentro de 30 segundos se registra como lectura repetida sin otro débito. Un reintento con la misma clave devuelve el resultado original.

## Operaciones de la versión 0.4

**Correo y contraseña.** En Identidad elige Verificar correo. Para recuperar el acceso usa Olvidé mi contraseña en la pantalla de ingreso. Solicita el código y abre el buzón desde la computadora del proyecto. Sustituye el correo del ejemplo por el de tu cuenta.

```powershell
.\scripts\mail-local.ps1 -Correo pasajero@example.test -Tipo verify
.\scripts\mail-local.ps1 -Correo pasajero@example.test -Tipo reset
```

Cada código tiene ocho dígitos, vence en diez minutos y admite cinco intentos. Espera un minuto para solicitar otro. El cambio de contraseña cierra las sesiones y revoca el pase anterior. Para volver a viajar vincula el dispositivo. El buzón local permite ensayar el recorrido sin probar la propiedad de una dirección real. Para entrega externa configura SMTP_URL y MAIL_FROM en .env y reinicia la API. El buzón y los respaldos son privados y quedan fuera de Git.

**Transferencias.** Registra dos cuentas y recarga S/ 10 en la primera. Pulsa Enviar saldo, escribe el correo de la segunda, indica 3,25 y revisa el destino antes de confirmar. Deben quedar S/ 6.75 y S/ 3.25 respectivamente. Actualiza la cuenta receptora. Al perder la respuesta utiliza Consultar envío pendiente para recuperar el resultado de la misma operación. Los importes se expresan en saldo académico.

**Adjuntos.** En Identidad elige el tipo de solicitud, completa referencia y detalle y selecciona una foto del documento y un retrato desde el teléfono. Las imágenes son opcionales. Usa solo imágenes ficticias. Para quitarlas antes del envío pulsa el mismo botón. En Solicitudes el administrador abre Revisar y Consultar fotografías. La consulta queda auditada. La aprobación es manual. No hay comparación facial automática.

**Tarifas.** Desde el panel, abre Tarifas. Los precios se guardan en céntimos pares para dividir el medio pasaje sin redondear. El horario de Lima empieza a las 05:00 y termina a las 24:00 por defecto. Se aplica a universidad e instituto. Fuera de esa franja se cobra tarifa completa. Los escolares mantienen su descuento todo el día. Los cambios afectan solo a los próximos viajes.

**Reportes.** Resumen y reportes muestra cantidad e importe por tipo y empresa. Las barras comparan operaciones. Excel y PDF exportan todos los movimientos, incluidos los anteriores a los 200 más recientes de la tabla. Cada envío genera dos apuntes. No sumes ambos como ingresos.

**Respaldo.** Ejecuta `.\scripts\backup-local.ps1` desde la raíz con Docker activo. El archivo en .local/backups incluye los datos de la base y los adjuntos. Consérvalo fuera de la entrega pública.

## Errores y recuperación

- **Credenciales inválidas:** distinguir cuenta pasajero, lector o administrador y el modo demo/conectado. Usar las contraseñas actuales de la base de datos; la API no admite las cuentas visuales anteriores.
- **Respuesta perdida al recargar:** las pruebas automatizadas generan el timeout; el recorrido normal ya no permite elegir resultados. El servidor conserva el abono y la app ofrece **Consultar recarga pendiente**. Reintentar una vez muestra el mismo abono. No crear una segunda recarga para reemplazar una operación sin confirmar.
- **Red interrumpida en lector:** consultar el cobro pendiente con la misma cuenta/servidor. Se conserva la clave en almacenamiento privado aunque se cierre la app; la contraseña no se guarda.
- **Desafío vencido/pase bloqueado:** preparar otro viaje y volver a autorizar biometría. Cambiar de pantalla o dejar la app pasajero cierra la autorización local.
- **Saldo insuficiente:** no hay débito; recargar y preparar un nuevo viaje.
- **Biometría no disponible:** configurar biometría fuerte en el sistema. No se sustituye por un botón de aprobación. Cambiar huellas puede invalidar la clave: revocar y renovar, volver a vincular.
- **Sin NFC/HCE:** el emulador sirve para saldo y formularios, no acredita el intercambio físico. Confirmar soporte en ambos teléfonos.

## Pruebas y límites

`npm test` ejecuta integración API contra un esquema PostgreSQL temporal aislado y lo elimina al terminar. Requiere `.env`, PostgreSQL activo y la API compilada. Cubre autorización, aprobación, recargas, transbordo, concurrencia, firmas, vencimiento y revocación.

`npm run test:admin` verifica con Chrome el rechazo de una cuenta pasajero en el panel y la aprobación/revocación administrativa. Requiere Chrome instalado, API y panel activos; usa datos ficticios y lee las credenciales desde `.env` sin incluirlas en el test.

Desde `apps/passenger`:

```powershell
.\gradlew.bat :app:testQaUnitTest :app:lintDebug :reader:lintDebug
.\gradlew.bat :app:connectedQaAndroidTest
```

La última orden necesita emulador iniciado y servidor en puerto 3001. Usa la variante `.qa`, separada de la sesión habitual. Las pruebas Android crean únicamente cuentas ficticias de prueba en el servidor local.

Pendiente de aceptación: instalar en los dos teléfonos, comprobar autorización biométrica y NFC físico, pérdida de red real durante el viaje y reintento tras reiniciar el lector. No declarar estos casos aprobados solo porque compilan o pasan las pruebas de servidor.

Siguen fuera del alcance local la consulta oficial de registros, la comparación facial con prueba de vida, los pagos bancarios, las transferencias de dinero real y el despliegue público. Usa únicamente documentos y fotos ficticios.

Referencias técnicas: [Android HCE](https://developer.android.com/develop/connectivity/nfc/hce), [Android Keystore](https://developer.android.com/privacy-and-security/keystore), [autenticación biométrica](https://developer.android.com/identity/sign-in/biometric-auth).
