# MoviWallet · Entrega del Grupo 2

Los archivos de esta carpeta proceden de MoviWallet_DAM_G2.zip del 12 de diciembre. El informe, las capturas y el diagrama describen el prototipo de esa entrega. Para instalar la aplicación actual consulta la [guía de la versión conectada](../sistema-conectado.md).

## Material original

- [Informe en Word](Informe_MoviWallet_DAM_G2.docx) y [versión PDF](Informe_MoviWallet_DAM_G2.pdf).
- [Arquitectura en SVG](arquitectura.svg) y [PNG](arquitectura.png).
- [Inicio](capturas/inicio.png), [pago](capturas/pagar-pasaje.png), [procesamiento](capturas/procesando.png) y [resultado](capturas/pago-aprobado.png).
- [Principios de diseño](principios-diseno-ui.md) y [propuesta de flujo, registros y arquitectura](flujo-y-arquitectura.md).

## Integración del 13 de diciembre

Movi acompaña el acceso, la espera, el reposo y los resultados. La tarjeta combina el importe animado con los niveles de saldo, símbolos y barras. La app respeta la opción de quitar animaciones del sistema.

En Identidad, el pasajero con documento aprobado puede solicitar el beneficio escolar o de instituto. El administrador revisa la referencia y el detalle desde Solicitudes. Mientras esté pendiente, se conserva el perfil vigente. La API comprueba la vigencia y registra el perfil aplicado en cada comprobante de viaje.

El medio pasaje de los tres perfiles estudiantiles cuesta S/ 1.00 en A y S/ 1.25 en B. Un transbordo válido de A a B reduce el segundo importe a S/ 0.75. Los pases gratuitos no abren una ventana de viajes pagados. Al iniciar la API actualizada, PostgreSQL admite los dos perfiles nuevos sin borrar las solicitudes anteriores.

La versión 0.4 añade el horario configurable para universidad e instituto, las transferencias de saldo, las fotos de solicitud, los reportes y la recuperación de acceso. Los servicios institucionales y las rutas alternativas del informe original siguen siendo propuestas. Consulta la guía actual para la exposición.
