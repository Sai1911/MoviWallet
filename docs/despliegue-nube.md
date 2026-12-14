# Subir MoviWallet a internet (Supabase + Render)

La base de datos vive en **Supabase** y el servidor (API + panel de administración) en **Render**, los dos con plan gratuito. El panel queda en la misma dirección que la API.

## 1. Base de datos en Supabase

1. Entra a <https://supabase.com/dashboard> con tu cuenta y crea un proyecto nuevo:
   - **Name:** `moviwallet`
   - **Database password:** genera una y guárdala.
   - **Region:** East US (North Virginia), la misma región que Render.
2. Cuando el proyecto esté listo, toca **Connect** (arriba) y elige **Session pooler**. Copia la cadena, que tiene esta forma:
   `postgresql://postgres.xxxxxxxx:[YOUR-PASSWORD]@aws-0-us-east-1.pooler.supabase.com:5432/postgres`
3. Reemplaza `[YOUR-PASSWORD]` por la contraseña del paso 1 y no agregues `?sslmode=...` al final.

Usa el *Session pooler* y no la conexión directa, porque Render no se conecta por IPv6. Las tablas se crean solas al arrancar el servidor, en el esquema `moviwallet` y no en `public`, para que la API de datos de Supabase no las publique. Opcional: en **Project Settings > Data API** puedes desactivar la API de datos, porque MoviWallet no la usa.

## 2. Servidor en Render

1. Entra a <https://dashboard.render.com> con tu cuenta y conecta GitHub.
2. Ve a **New > Blueprint** y elige el repositorio `Sai1911/MoviWallet`, rama `main`. Render lee el archivo `render.yaml`.
3. Te pedirá dos valores:
   - **DATABASE_URL:** la cadena de Supabase del paso anterior.
   - **ADMIN_PASSWORD:** la contraseña del administrador en la nube. Usa una nueva y larga, no la de la demo local.
   - **DEMO_PASSENGER_PASSWORD:** la contraseña de las cuentas de presentación (rosa@, luis@, ana@…). Así no sirven las del repositorio público.
4. Toca **Apply**. La primera compilación tarda unos minutos.
5. Al terminar tendrás una dirección como `https://moviwallet-xxxx.onrender.com`:
   - **Panel:** abre esa dirección e ingresa con `admin@moviwallet.test` y tu ADMIN_PASSWORD.
   - **Comprobación:** `https://moviwallet-xxxx.onrender.com/api/v1/health` debe responder `{"ok":true}`.

## 3. App apuntando a la nube

Compila el APK con la dirección de Render:

```
cd apps/passenger
.\gradlew.bat :app:assembleDebug -PapiUrl=https://moviwallet-xxxx.onrender.com
```

El APK queda en `apps/passenger/app/build/outputs/apk/debug/app-debug.apk`. La dirección también se puede cambiar en la pantalla de ingreso de la app, en **Dirección del servidor**.

## Ten en cuenta

- **Arranque en frío:** en el plan gratuito, Render apaga el servidor tras 15 minutos sin uso y tarda cerca de un minuto en despertar. Mientras tanto, la app muestra "Sin conexión" y deja pagar con el saldo guardado. Luego se pone al día sola.
- **Cuentas de pasajeros de presentación:** `rosa@`, `luis@` y las demás se crean con la contraseña de `DEMO_PASSENGER_PASSWORD`. Para no crearlas, cambia `DEMO_ACCOUNTS` a `false` en Render (Environment).
- **Correos:** sin `SMTP_URL`, los códigos por correo no salen del servidor. Para enviarlos de verdad, agrega `SMTP_URL` y `MAIL_FROM` en Render.
