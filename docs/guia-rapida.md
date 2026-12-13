# Guía rápida: abrir cada vista de MoviWallet

Esta guía sirve para presentar el sistema completo en una computadora con Windows. Para el detalle técnico, revisa [sistema-conectado.md](sistema-conectado.md).

## Cuentas listas para usar

La API crea estas cuentas la primera vez que arranca y, después, en cada arranque vuelve a aplicar las contraseñas de administración y de los lectores.

| Vista | Correo | Contraseña |
|---|---|---|
| Panel de administración | `admin@moviwallet.test` | `MoviAdmin-2026` |
| Lector, Empresa A | `lector.a@moviwallet.test` | `MoviLectorA-2026` |
| Lector, Empresa B | `lector.b@moviwallet.test` | `MoviLectorB-2026` |
| Pasajeros (todos) | ver tabla siguiente | `MoviPasajero-2026` |

| Pasajero | Correo | DNI | Saldo inicial | Qué muestra |
|---|---|---|---|---|
| Rosa Elena Quispe Huamán | `rosa@moviwallet.test` | 45678912 | S/ 20.00 | Identidad y medio pasaje universitario ya aprobados. Lista para vincular y pagar. |
| Luis Alberto Mendoza Rojas | `luis@moviwallet.test` | 47851236 | S/ 10.00 | Sin aprobar. Al pedir identidad y luego "Estudiante de instituto", ambas se aprueban al instante. Si pide "Universitario", se rechaza. |
| Ana Lucía Torres Vega | `ana@moviwallet.test` | 70123456 | S/ 5.00 | Escolar. Identidad y "Escolar" se aprueban al instante. |
| Carlos Andrés Ramírez Soto | `carlos@moviwallet.test` | 41239876 | S/ 0.00 | Policía con pase libre ya aprobado. |
| María del Carmen Flores Paredes | `maria@moviwallet.test` | 43218765 | S/ 3.00 | Identidad aprobada. Al pedir CONADIS se aprueba el pase libre. |

Para crear una cuenta nueva desde la app, usa uno de estos DNI con el mismo nombre del padrón (en el panel, sección **Padrones**):

- `46543210` Jorge Luis Castillo Núñez: su CONADIS es moderado y el pase libre se rechaza.
- `48765432` Valeria Chávez Gutiérrez: su matrícula universitaria venció y se rechaza.
- Un DNI que no esté en el padrón queda **En revisión** para aprobarlo a mano desde el panel.

> Si ya tenías un archivo `.env` de antes, cambia en él `ADMIN_PASSWORD`, `READER_A_PASSWORD` y `READER_B_PASSWORD` por las contraseñas de la tabla, o borra esas tres líneas. Al reiniciar la API quedan actualizadas.

## Paso 1. Encender el servidor y el panel

1. Abre **Docker Desktop** y espera a que diga que está corriendo.
2. Abre **PowerShell** en la carpeta `MoviWallet`.
3. La primera vez, ejecuta `.\scripts\setup-local.ps1`. Crea la base de datos, instala dependencias y compila.
4. Ejecuta `.\scripts\start-local.ps1`. Deja la API en el puerto 3001 y el panel en el 3000.
5. Comprueba que funciona: abre http://localhost:3001/api/v1/health en el navegador. Debe mostrar `"ok":true`.

## Paso 2. Abrir el panel de administración

1. En el navegador, entra a **http://localhost:3000**.
2. Ingresa con `admin@moviwallet.test` / `MoviAdmin-2026`.
3. Recorre el menú de la izquierda:
   - **Solicitudes:** lo que piden los pasajeros, con su estado y su origen (padrón o revisión del equipo). **Revisar** sirve para aprobar, rechazar o anular.
   - **Resumen y reportes:** totales y descarga en Excel o PDF.
   - **Tarifas:** precio de cada empresa y horario del medio pasaje.
   - **Movimientos:** recargas, viajes y envíos.
   - **Credenciales:** celulares vinculados. Desde aquí se pueden revocar.
   - **Padrones:** las personas que la API reconoce (identidad, matrícula, policía y CONADIS). Con **+ Agregar persona** sumas a alguien a cada padrón y con **Quitar** lo sacas. Para que un beneficio se apruebe solo, la persona debe estar en **Identidad** (mismo DNI y nombre con el que se registra) y en el padrón del beneficio. Si ya tenía una solicitud pendiente, se aprueba al guardar.
   - **Auditoría:** quién hizo cada cambio, incluidas las aprobaciones automáticas.

## Paso 3. Abrir la app del pasajero

**En el emulador de Android Studio**

1. Abre Android Studio, elige **Open** y selecciona `MoviWallet/apps/passenger`.
2. Espera a que termine **Gradle Sync**.
3. Enciende un emulador (Device Manager, ▶).
4. Arriba, en la lista de módulos, elige **app** y pulsa **Run ▶**. También puedes ejecutar `.\local.ps1 run` en PowerShell dentro de `apps/passenger`.
5. Ingresa con `rosa@moviwallet.test` / `MoviPasajero-2026`. El emulador ya apunta a `http://10.0.2.2:3001`.

**En un celular real**

1. Activa **Opciones de desarrollador → Depuración USB** y conecta el celular por cable.
2. En PowerShell: `adb reverse tcp:3001 tcp:3001`.
3. Instala con **Run ▶** desde Android Studio, eligiendo tu celular.
4. En la pantalla de ingreso toca **Conexión** y escribe `http://127.0.0.1:3001`.
5. Ingresa con una de las cuentas de pasajero.

**Qué mostrar**

La barra de abajo tiene **Inicio**, **Historial**, el botón grande **Pagar** al centro, **Recargar** y **Mi cuenta**.

- **Inicio:** saldo con color, símbolo y barras; accesos a **Recargar** y **Enviar saldo** (por ejemplo, a `luis@moviwallet.test`); últimos movimientos.
- **Recargar:** vincula una tarjeta de prueba (ver abajo), elige S/ 5, 10, 20, 50 u otro monto entre S/ 1 y S/ 500, revisa el resumen y toca **Recargar S/ …**. Con la tarjeta `4000 0000 0000 0002` el cobro se rechaza y el saldo no cambia.
- **Mi cuenta** con Luis: toca **Confirmar mi identidad** y sigue los 3 pasos: foto del frente del DNI, selfie (en el emulador la cámara muestra una escena virtual; también puedes elegir una imagen de la galería) y **Verificar mi identidad**. Verás el avance y luego «¡Identidad confirmada!». Luego entra a **Medio pasaje o pase libre**, elige **Estudiante de instituto**, escribe el código `SEN-88412` y envía: se aprueba también.
- **Pagar:** guía de 3 pasos, tarifas y descuento por transbordo.
- **Mi cuenta → Letra más grande:** agranda todos los textos.

## Paso 4. Pagar el pasaje

La app se abre con **huella, rostro o el PIN del celular** (en el emulador de la demo, PIN `1111`). Sin desbloquearla no se ve ni se usa nada. Si queda más de un minuto en segundo plano, se bloquea otra vez.

1. Con Rosa: **Pagar → Vincular este dispositivo** (una sola vez por celular).
2. En **Pagar con NFC** toca **Empresa A** o **Empresa B**.
3. Se muestra el pago con NFC y en un par de segundos sale **¡Pago aprobado!** con el monto, la empresa y el saldo. No pide huella otra vez: ya la pidió al abrir la app.
4. Para el transbordo, paga después en la otra empresa antes de que pasen 2 horas: se descuentan S/ 0.50.

Cómo funciona por dentro: el validador del bus de esa empresa emite un desafío de un solo uso, el celular lo firma con su llave guardada en el hardware del teléfono y la API cobra. En esta versión el desafío viaja por internet en lugar de por NFC, así se puede presentar con un solo celular o con el emulador. El módulo **reader** sigue en el repositorio para quien quiera probar el cobro con dos celulares reales.

## Pagar sin internet

Si el celular pierde la conexión, el pago sigue funcionando. Aparece un aviso arriba con el saldo disponible.

1. Cada viaje se firma en el celular y se descuenta del último saldo confirmado por el servidor. No hay un número máximo de viajes: el límite es ese saldo.
2. Si el saldo no alcanza, la app no cobra y te pide recargar cuando vuelva internet.
3. Los viajes aparecen en **Movimientos** como **Pendiente**.
4. Cuando vuelve la conexión, la app los registra sola (o al tocar actualizar) y el saldo queda al día. Si el precio final fue distinto (por ejemplo, un transbordo), se ajusta en ese momento.

Para probarlo en el emulador: `adb shell svc wifi disable` y `adb shell svc data disable` (o apaga el servidor), paga, y luego vuelve a activarlos con `enable`.

## Pasaje de emergencia

Si al pasajero no le alcanza el saldo, la API le adelanta el pasaje hasta **S/ 10**, sin intereses. Requisitos: identidad aprobada, celular vinculado y una tarjeta (la misma que usa para recargar). Se ve en **Mi cuenta → Pasaje de emergencia**.

- La siguiente recarga paga primero lo adelantado.
- Si no recarga en **72 horas**, se cobra a la tarjeta. Si la tarjeta rechaza el cobro, el adelanto se pausa hasta que pague.
- Mientras deba, no puede enviar saldo ni quitar la tarjeta.
- La API nunca guarda el número completo ni el CVV: solo la marca, los últimos 4 dígitos y un token.

Tarjetas que acepta la pasarela local (cualquier nombre, fecha futura como `12/30` y CVV `123`):

| Número | Resultado |
|---|---|
| `4242 4242 4242 4242` | Visa, cobro aprobado |
| `5555 5555 5555 4444` | Mastercard, cobro aprobado |
| `4000 0000 0000 0002` | Visa, cobro rechazado |

Para mostrarlo: entra como `rosa@moviwallet.test`, vincula la Visa y paga pasajes hasta que el saldo llegue a S/ 0. El siguiente viaje sale como **pasaje de emergencia**, y en la app aparece la deuda con su fecha de cobro. El panel la muestra en **Resumen y reportes**.

## Códigos por correo

"Verificar correo" y "Olvidé mi contraseña" envían un código de 8 dígitos. Si no configuraste SMTP en `.env`, el código queda en un archivo de texto dentro de `MoviWallet/.local/mail/local/`.

## Si algo no abre

| Síntoma | Solución |
|---|---|
| El panel no carga | Revisa que Docker esté encendido y vuelve a ejecutar `.\scripts\start-local.ps1`. Los errores quedan en `.local/admin-error.log`. |
| La app dice "No pudimos conectarnos" | Revisa la dirección en **Conexión**: `http://10.0.2.2:3001` en el emulador, `http://127.0.0.1:3001` en un celular con `adb reverse`. |
| "Correo o contraseña incorrectos" con admin o lector | Actualiza las tres contraseñas en `.env` (ver arriba) y reinicia la API. |
| "Demasiados intentos" | Espera un minuto. |
