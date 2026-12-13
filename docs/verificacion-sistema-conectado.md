# Verificación del sistema conectado

## Actualización del 7 de diciembre de 2026

- Tarjeta de saldo con colores, iconos, texto y barras: bajo < S/ 5; medio desde S/ 5 hasta S/ 9.99; óptimo desde S/ 10.
- Siete pruebas unitarias aprobadas (cinco existentes y dos de límites/transiciones de saldo).
- Doce pruebas instrumentadas Android aprobadas, incluidas lectura de estados, capturas de los tres niveles, texto al 200 % en tarjeta estrecha y regresión del flujo conectado.
- Texto blanco contra los extremos de los gradientes: contraste calculado entre 7.07:1 y 10.63:1. Los símbolos y textos permiten distinguir los niveles sin depender del color.
- APK pasajero y lector generados; Android Lint sin errores. El lector muestra la duración de su última consulta de cobro al servidor.
- Inicio normal directo en la billetera conectada; sin acceso al prototipo ni selectores de resultados de pruebas desde ese recorrido. Información del servicio conserva la explicación de recargas sin cargos bancarios y revisión documental manual.
- NFC físico y biometría en los teléfonos reales siguen pendientes. Esta actualización no acredita esas pruebas ni integración con entidades oficiales.

## Verificación previa

Fecha: 5 de diciembre de 2026. Alcance: versión local 0.3, datos y saldos ficticios.

| Verificación ejecutada | Resultado |
|---|---|
| API NestJS + PostgreSQL, integración en esquema aislado | 19 pruebas aprobadas |
| Motor de tarifas Android, pruebas unitarias | 5 pruebas aprobadas |
| Android en emulador Medium Phone, variante QA | 10 pruebas aprobadas |
| Panel Next.js en Chrome, acceso y revisión administrativa | 1 prueba aprobada |
| Compilación API y panel | Correcta |
| APK debug pasajero y lector | Generados |
| Android Lint, ambos módulos | Cero errores; quedan advertencias de dependencias, compatibilidad y recomendaciones |
| Script de inicio con PostgreSQL, API y panel existentes | Correcto; responde en puertos 3001 y 3000 |

Total: **35 pruebas automáticas aprobadas**. Los ensayos HTTP de firma usan claves de prueba; no son una validación de NFC por radio.

## Cobertura nueva comprobada

- Registro, login inválido, revocación de sesión y permisos de roles.
- Identidad previa obligatoria, aprobación administrativa y rechazo de autoasignación de beneficios.
- Recarga única ante solicitudes simultáneas o respuesta perdida; rechazo sin abono.
- Tarifas normal y universitaria, transbordo, límite de 120 minutos, saldo insuficiente y competencia entre lectores.
- Firma alterada, lector ajeno, desafío repetido o vencido, credencial revocada e identidad vencida.
- Perfil PNP de laboratorio con comprobante de importe cero.
- Android: recarga e historial del servidor, persistencia al recrear la pantalla y envío de solicitud de identidad.
- Android: recarga confirmada después de respuesta perdida, sesión vencida y nuevo login, sin duplicación del abono.
- Android: sesión cifrada y rechazo de APDU con AID ajeno o pase bloqueado.
- Chrome: pasajero rechazado en el panel, aprobación y revocación reflejadas en API, cierre de sesión.
- Regresión: demo visual y almacenamiento local anteriores.

## Lo que todavía requiere los dos teléfonos

- Autenticación biométrica fuerte y firma con clave del Keystore del equipo real.
- Selección de HCE e intercambio ISO-DEP entre pasajero y lector.
- Cobro normal y transbordo observados en ambos teléfonos y panel.
- Interrupción real de red durante el cobro y recuperación tras reiniciar el lector.
- Invalidación de clave por cambio de biometría y posterior vinculación.

Estos casos no están marcados como aprobados. Mantener fecha y hora automáticas en ambos teléfonos para validar los desafíos de 30 segundos.

Las instituciones y el dinero siguen simulados. No hay prueba de identidad civil, verificación oficial ni atestación remota que demuestre al servidor qué hardware generó la clave. Consultar la [guía de ejecución](sistema-conectado.md) para reproducir el laboratorio y conocer los límites.
