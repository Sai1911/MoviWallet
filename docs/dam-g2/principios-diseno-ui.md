# Principios de diseño de interfaz y lenguaje claro

Revisión de diciembre de 2026. Explica qué principios de diseño sigue la app del pasajero, de dónde salen y cómo se aplicaron. Sirve como base para la sección de requisitos no funcionales del informe (7.3.2, interfaz gráfica).

MoviWallet está pensada para cualquier pasajero: escolares, universitarios, adultos mayores y personas con discapacidad (ver [flujo-y-arquitectura.md](flujo-y-arquitectura.md)). Por eso la interfaz no puede depender de que la persona conozca términos técnicos ni de que vea bien colores claros o letras pequeñas.

## 1. Marco de referencia

| Fuente | Qué aporta | Por qué aplica a MoviWallet |
|---|---|---|
| ISO 24495-1:2023, lenguaje claro | Cuatro principios: el texto debe ser **relevante**, **fácil de encontrar**, **fácil de entender** y **fácil de usar**. Pide palabras conocidas, frases cortas y tono respetuoso | La app habla con público general, no con especialistas |
| Guía de lenguaje ciudadano (claro) de la Secretaría de Gobierno y Transformación Digital (PCM) | Lenguaje claro como estilo para los contenidos de gob.pe | Es la referencia peruana para servicios digitales dirigidos a ciudadanos |
| Heurísticas de Nielsen (1994, NN/g) | Diez principios de usabilidad. La n.° 2, *coincidencia entre el sistema y el mundo real*, pide usar el lenguaje del usuario y no la jerga interna | El equipo hablaba de "operador", "ventana" o "credencial NFC"; el pasajero, no |
| WCAG 2.2 nivel AA (W3C) | Contraste de texto de 4.5:1, objetivos táctiles de al menos 24 × 24 px, autenticación sin pruebas cognitivas | El lineamiento peruano de plataformas digitales accesibles (SGTD, PCM) toma WCAG 2.2 como base y AA como meta |
| Guía de accesibilidad de Android | Objetivos táctiles de 48 × 48 dp, contraste 4.5:1 para texto normal y 3:1 para íconos, `contentDescription` en elementos sin texto, pruebas con TalkBack y Accessibility Scanner | Es la plataforma de la app |
| NN/g y revisiones académicas sobre adultos mayores | El texto pequeño y de color claro es uno de los problemas más frecuentes; los íconos sin texto se entienden mal; conviene una navegación simple y constante | Los adultos mayores son parte del público de transporte público |

## 2. Principios adoptados

1. **Hablar como el pasajero.** Se usan palabras de la calle: *celular*, *pasaje*, *empresa de transporte*, *monto*. Si una palabra técnica es inevitable, se acompaña con lo que significa.
2. **Una pregunta por pantalla.** Los títulos dicen qué se espera de la persona: "¿En qué transporte vas a viajar?", "¿Cuánto quieres recargar?".
3. **Decir siempre qué pasó con el dinero.** Cada error aclara si se cobró o no y cómo quedó el saldo: "No te cobramos nada", "tu saldo sigue igual".
4. **Ser honestos con lo simulado, en palabras simples.** En lugar de "prototipo", "simulado" o "demo" se usa siempre la misma fórmula: "Esto es una prueba".
5. **Un mismo término para lo mismo.** "Pago aprobado" en el resultado y en el comprobante; "movimientos" en inicio, billetera y comprobante; "Intentar de nuevo" en todos los errores.
6. **Ícono siempre con texto.** Ningún botón importante depende solo de un ícono; la barra inferior y los accesos rápidos llevan etiqueta.
7. **Contraste suficiente.** Todo color usado como texto cumple 4.5:1 sobre blanco.
8. **Letra legible.** El texto más pequeño de la app pasa a 12–13 sp.
9. **Controles grandes.** Botones principales a todo el ancho y objetivos táctiles de al menos 48 dp (componentes de Material 3).
10. **Prevenir errores antes de corregirlos.** Hay confirmación antes de recargar y antes de cerrar sesión o borrar datos, y se rechaza el doble cobro.

## 3. Cambios de lenguaje en la app

| Antes | Ahora | Principio |
|---|---|---|
| Pagar con NFC | Pagar pasaje | 1 |
| Operador A / Operador B | Empresa A / Empresa B | 1 |
| Metro · Tren urbano / Bus · Corredores | Tren o metro / Bus | 1 |
| Operadores y tarifas · Tarifas | Empresas y precios · Precios | 1 |
| Transbordo · ventana de 120 minutos | Descuento por cambio de transporte · "tienes 120 minutos" | 1 |
| Ventana vencida / Sin ventana activa | Descuento vencido / Sin descuento por ahora | 1 |
| Regular / Perfil universitario · Tipo de perfil | Pasaje completo / Medio pasaje universitario · Tipo de pasaje | 1 |
| Tarifa base | Pasaje completo | 1 |
| Credencial NFC · Credencial inválida | Pagar con el celular · No reconocimos tu celular | 1 |
| Lectura repetida | Ya pagaste este viaje | 1, 3 |
| Saldo insuficiente | No te alcanza el saldo | 1 |
| Pago autorizado | Pago aprobado | 5 |
| Pasarela de pagos · Se acreditaron S/ 10 | Banco · Agregamos S/ 10.00 a tu saldo | 1 |
| Importe | Monto | 1 |
| Tiempo de espera agotado / Timeout | El banco no responde | 1 |
| Error de conexión / Sin conexión | Sin internet | 1, 5 |
| Reintentar | Intentar de nuevo | 5 |
| Código (comprobante) | N.° de operación | 1 |
| No tiene validez tributaria | No es boleta ni factura | 1 |
| Biometría (demo) · Notificaciones (demo) · Configuración | Entrar con tu huella (de prueba) · Avisos (de prueba) · Ajustes | 1, 4 |
| Explorar con cuenta demo | Entrar con cuenta de prueba | 4 |
| Acceso simulado. Usa datos ficticios… | Esto es una prueba: usa datos inventados… | 4 |
| Mínimo 6 caracteres · Ingresa un correo válido | Usa al menos 6 letras o números · Escribe un correo como nombre@correo.com | 1, 10 |
| Reiniciar demostración | Empezar la prueba de cero | 4 |
| Validando credencial y calculando tarifa… | Revisando tu saldo y el precio… | 1 |

## 4. Cambios visuales de accesibilidad

| Elemento | Antes | Ahora | Contraste sobre blanco |
|---|---|---|---|
| Verde de éxito (`Success`) | #0FA67C | #0B7A5B | 3.10 → 5.32 |
| Ámbar de aviso (`Warning`) | #F59E0B | #B45309 | 2.15 → 5.02 |
| Rojo de error (`ErrorRed`) | #E5484D | #C62828 | 3.91 → 5.62 |
| Color de Empresa B | #00A6B8 | #00788A | 2.94 → 5.18 |
| Etiqueta "Con descuento" | texto menta (2.12) | texto verde de éxito | → 5.32 |
| `bodySmall` / `labelMedium` / `labelSmall` | 12 / 12 / 11 sp | 13 / 13 / 12 sp | — |

El menta, el azul y el degradado de la marca se mantienen como decoración y fondos, donde no transmiten información con texto.

## 5. Pendientes

- Probar la app con TalkBack y con Accessibility Scanner y registrar los resultados.
- Comprobar que el texto no se corte con el tamaño de letra del sistema al 200 %.
- Hacer una prueba corta con cinco personas de distintos perfiles (escolar, universitario, adulto mayor, persona con discapacidad visual) usando el recorrido de la demo, y anotar las palabras que no entiendan.
- Agregar descripciones accesibles a los íconos que informan un estado (por ejemplo, el círculo del descuento).
- El plan del PMV, las diapositivas y la API siguen usando "operador" como término interno. En la interfaz se dice "empresa".

## Fuentes

- [ISO 24495-1:2023, Plain language — Part 1](https://www.iso.org/standard/78907.html) y [resumen en AccessibleEU](https://accessible-eu-centre.ec.europa.eu/content-corner/digital-library/iso-24495-12023-plain-language-part-1-governing-principles-and-guidelines_en)
- [Indecopi presenta una guía de lenguaje claro (El Peruano)](https://elperuano.pe/noticia/310072-como-entender-mejor-las-decisiones-del-estado-indecopi-presenta-una-guia-de-lenguaje-claro)
- [Secretaría de Gobierno y Transformación Digital](https://www.gob.pe/7025)
- [Lineamiento para el diseño y desarrollo de servicios o plataformas digitales accesibles](https://www.gob.pe/96953-lineamiento-para-el-diseno-y-desarrollo-de-servicios-o-plataformas-digitales-accesibles)
- [Normativas que regulan la accesibilidad digital en Perú (PCM)](https://www.gob.pe/institucion/pcm/colecciones/73043-normativas-que-regulan-la-accesibilidad-digital-en-peru)
- [Nielsen Norman Group: 10 Usability Heuristics](https://www.nngroup.com/articles/ten-usability-heuristics/)
- [W3C: What's New in WCAG 2.2](https://www.w3.org/WAI/standards-guidelines/wcag/new-in-22/)
- [Android: accesibilidad en el diseño](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility)
- [Android: hacer las apps más accesibles](https://developer.android.com/guide/topics/ui/accessibility/apps)
- [NN/g: Why Design for Older Adults?](https://www.nngroup.com/alertbox/seniors.html)
- [Design Guidelines of Mobile Apps for Older Adults: Systematic Review (JMIR mHealth)](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC10557006/)

## Anexo: Movi y la fluidez de la app

**Movi** es el personaje de MoviWallet: un boletito de transporte con cara, inspirado en el boleto de papel de las combis de Lima (talón menta con troquel y número de serie). Es un dibujo original hecho en código (`ui/components/Mascot.kt`), con los colores de la marca, y no usa imágenes externas.

| Expresión | Dónde aparece | Gesto |
|---|---|---|
| Saluda | Bienvenida e inicio | Mueve el brazo tres veces |
| Feliz | Pago o recarga aprobada | Salta dos veces |
| Preocupado | Errores y saldo insuficiente | Tiembla un instante y levanta las cejas |
| Esperando | Mientras se cobra o se recarga | Mira de un lado a otro |
| Tranquilo | Pantallas sin movimientos | Respira y parpadea |

Movi es decorativo: el texto de cada pantalla dice siempre lo que pasó, y junto a Movi aparece un ícono (visto o alerta) para quien no interprete su cara. Por eso los lectores de pantalla lo omiten.

Fluidez agregada, siempre como respuesta a una acción de la persona:

- Transiciones entre pantallas: entran por la derecha al avanzar y salen por la derecha al volver; entre pestañas, un fundido.
- Cambio suave entre los pasos del pago y de la recarga.
- El saldo cuenta hasta el nuevo monto después de recargar o pagar.
- Los botones se hunden levemente al tocarlos.

Si el celular tiene desactivadas las animaciones (Ajustes → Accesibilidad → Quitar animaciones), Movi queda quieto y las transiciones se desactivan.
