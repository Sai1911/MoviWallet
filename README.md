# MoviWallet

Prototipo académico de una billetera para transporte público: saldo simulado, recargas, viajes con distintos operadores, descuentos por transbordo e historial.

## Estado actual

Proyecto de un equipo de cinco integrantes. La primera aplicación Android local está en `apps/passenger`, construida con Kotlin y Jetpack Compose.

**Versión local 0.4 (13 de diciembre de 2026).** Incluye recuperación de acceso, verificación de correo, transferencias de saldo académico, adjuntos de identidad, tarifas editables, gráficos y reportes Excel y PDF. Incluye backend NestJS/PostgreSQL, panel administrativo Next.js y un modo conectado en Android con cuentas, recargas de laboratorio, solicitudes de identidad y beneficios, historial, credenciales de dispositivo y autorización biométrica. La app lectora Android intercambia desafíos NFC con el pasajero. La validación física entre dos teléfonos sigue pendiente.

Desde el 7 de diciembre, la app abre directamente la billetera conectada. La tarjeta muestra saldo bajo, medio u óptimo mediante color, símbolo, barras y texto. El prototipo anterior se conserva con sus datos separados para pruebas de regresión. Una aprobación administrativa de laboratorio no verifica identidad civil ni consulta entidades públicas; el usuario puede consultar estas limitaciones en Información del servicio.

## Estructura

| Carpeta | Propósito previsto |
|---|---|
| `apps/passenger` | Aplicación Android del pasajero |
| `apps/reader` | Lector NFC de laboratorio en Android |
| `apps/admin` | Panel administrativo |
| `services/api` | Backend modular y reglas de negocio |
| `docs` | Plan, alcance y documentación del prototipo |

La implementación utiliza Kotlin y Jetpack Compose para ambas apps Android, NestJS para la API, PostgreSQL para persistencia y Next.js para el panel. No requiere hosting. Los pagos y las verificaciones institucionales son simulados.

## Documentación

- **[Guía rápida: cuentas y cómo abrir cada vista](docs/guia-rapida.md).**
- [Informe y recorrido interactivo para los cinco expositores](docs/entrega-0.4.html).

- [Material del Grupo 2 y diferencias con la versión conectada](docs/dam-g2/README.md).

- [Ejecutar el sistema conectado y probarlo con dos teléfonos](docs/sistema-conectado.md).
- [Plan de referencia del PMV y equipo de cinco integrantes](docs/plan-pmv.md).
- [Alcance inicial del prototipo de alta fidelidad](docs/prototipo-alta-fidelidad.md).
- [Guía de colaboración](CONTRIBUTING.md).
- [Ejecutar la app Android y presentar la demo](apps/passenger/README.md).

## Empezar

```sh
git clone https://github.com/Sai1911/MoviWallet.git
cd MoviWallet
```

Abrir `apps/passenger` como proyecto en Android Studio, sincronizar Gradle y ejecutar la configuración `app` en un emulador o teléfono Android 8.0 o superior. Consultar la guía de la aplicación para compilar por terminal.

## Datos de demostración

No se procesa dinero real ni existe conexión oficial con operadores, bancos o la ATU. Las tarifas y los perfiles estudiantiles del plan son ejemplos académicos. No subir contraseñas, archivos de entorno, claves de firma ni datos personales reales.
