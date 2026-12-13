# MoviWallet 0.4.0-local — verificación previa a distribución

13 de diciembre de 2026. Código base 5b2aba6 de codex/prototipo-android-local. Se extrajo el contenido de Git a una carpeta nueva y se reutilizó la configuración privada del equipo. Se retiró la copia temporal de .env al terminar. La instalación en otra computadora sigue pendiente.

| Verificación | Resultado |
|---|---|
| npm ci, compilación de API y panel, npm audit | Correctos, sin vulnerabilidades conocidas reportadas |
| Integración de API con esquema PostgreSQL aislado | 26/26 |
| Prueba del panel en Chrome con servicios locales | 1/1 |
| Pruebas unitarias del pasajero | 7/7 |
| Pruebas instrumentadas del pasajero en Medium Phone | 13/13 |
| Instalación y apertura de ambos APK actualizados | Correctas en el emulador |
| Android Lint | 0 errores, 20 advertencias del pasajero y 9 del lector |
| Firma v2 y alineación de los dos APK | Correctas, certificado Android Debug |

El primer arranque de la API aislada superó el límite de espera de la suite. Se amplió la espera inicial a 60 segundos sin cambiar las aserciones. Se comprobaron además la persistencia tras reinicio, la repetición de la misma recarga sin duplicación y el rechazo de un perfil tarifario enviado por el cliente.

Las 47 pruebas corresponden al código funcional del commit. Tras corregir localmente la versión de los paquetes, la guía y la actividad inicial del script, se recompilaron los dos APK, se ejecutó Lint y se verificaron instalación, apertura, firma y alineación. El lector carece de pruebas unitarias propias. El panel y Android utilizaron los servicios locales ya instalados. Las cuentas generadas son ficticias.

## Huellas SHA-256 de los instaladores verificados

- Pasajero, código 4, `C0163257FA4A759C185288C65AC7B6795553338923A6A568591F2F53F9C6BF32`
- Lector, código 2, `4E47FC98B80FC5FC3B90B8DF70AE6AC7203929E31B92813A2E4AA2E581835266`

## Prueba final pendiente

El emulador no informa capacidad NFC. Ejecutar la [guía de dos teléfonos](sistema-conectado.md) con el pasajero y el lector. Registrar la autorización biométrica, la firma en Keystore y la lectura HCE. Con tarifa regular inicial, verificar S/ 10 → S/ 8 → S/ 6. Repetir el toque, cortar la red, reiniciar el lector y recuperar el cobro sin un segundo débito. Validar el rechazo después de revocar la credencial. El correo se probó con buzón local. No se ha certificado una integración externa ni una firma de producción.
