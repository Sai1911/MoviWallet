# Flujo del sistema y arquitectura (revisión de diciembre de 2026)

Este documento actualiza el flujo de MoviWallet según dos observaciones del docente:

1. **Segmentación demográfica de tarifas**: tomar como referencia a CONADIS y a los demás grupos con tarifa diferenciada por ley, en lugar de distinguir solo entre "regular" y "universitario".
2. **Validación con bases de datos**: investigar con qué registros se puede comprobar que una persona es universitaria, tiene discapacidad, etc.

Sigue siendo un prototipo académico: las consultas a entidades públicas se **simulan** con adaptadores. La sección 3 explica por qué no se pueden consultar directamente y qué haría falta para hacerlo.

La imagen [arquitectura.svg](arquitectura.svg) contiene la misma arquitectura de la sección 4, lista para la PPT y el informe.

## 1. Segmentos tarifarios

| Segmento | Tarifa | Base legal | Documento que lo acredita | Fuente de validación |
|---|---|---|---|---|
| Regular | 100 % | — | DNI | RENIEC (identidad) |
| Universitario o de instituto superior | 50 % (medio pasaje) | Ley 26271 | Carné universitario vigente (SUNEDU) o carné de educación superior (MINEDU) | SUNEDU / MINEDU |
| Escolar | 50 % (medio pasaje) | Ley 26271 | Carné o constancia de matrícula vigente | MINEDU (por confirmar el servicio) |
| Persona con discapacidad severa | 0 % (pase libre) | Ley 30412, que modifica la Ley 29973 | Carné CONADIS de discapacidad severa ("carné amarillo") | Registro Nacional de la Persona con Discapacidad (CONADIS) |

Notas:

- El medio pasaje universitario rige de 5:00 a 24:00 y no depende del destino del viaje. En el PMV la regla horaria se configura, no se fija en el código.
- La extensión del pase libre a personas con discapacidad **moderada** y a un acompañante se ha discutido en el Congreso, pero no se encontró confirmación de que sea ley. Se deja como regla configurable y desactivada.
- Las tarifas de los operadores A y B siguen siendo de demostración (S/ 2.00 y S/ 2.50).
- El descuento por transbordo (S/ 0.50) se aplica sobre la tarifa del segmento y nunca deja un importe negativo: con pase libre el importe es S/ 0.00 y no hay descuento que aplicar.

| Viaje | Regular | Universitario / escolar | Discapacidad severa |
|---|---|---|---|
| Operador A | S/ 2.00 | S/ 1.00 | S/ 0.00 |
| Operador B (sin transbordo) | S/ 2.50 | S/ 1.25 | S/ 0.00 |
| Operador B con transbordo | S/ 2.00 | S/ 0.75 | S/ 0.00 |

Un viaje con pase libre **se registra igual** en el historial (importe cero). Así el operador puede reportar viajes subsidiados y el pasajero conserva su comprobante.

## 2. Estado del beneficio

El segmento no es un campo que el usuario elige libremente: es un **beneficio** que pasa por verificación y tiene vigencia. La tarifa se calcula en el servidor con el beneficio vigente **en el momento del viaje**; si está pendiente, vencido o revocado, se cobra tarifa regular.

```mermaid
stateDiagram-v2
    [*] --> Regular
    Regular --> Pendiente: solicita beneficio y acepta el tratamiento de datos
    Pendiente --> Verificado: la fuente confirma
    Pendiente --> RevisionManual: la fuente no responde o no hay servicio
    RevisionManual --> Verificado: el administrador aprueba
    RevisionManual --> Rechazado: el administrador rechaza
    Pendiente --> Rechazado: la fuente niega
    Verificado --> Vencido: termina la vigencia del carné
    Verificado --> Revocado: el administrador revoca
    Vencido --> Pendiente: renueva
    Rechazado --> Pendiente: vuelve a solicitar
    Revocado --> Pendiente: vuelve a solicitar
```

## 3. Bases de datos para validar

| Dato a validar | Entidad | Qué se encontró | Uso en MoviWallet |
|---|---|---|---|
| Identidad (DNI, nombres) | RENIEC | Se consulta mediante la Plataforma de Interoperabilidad del Estado (PIDE) | Paso 1 de todo registro |
| Persona con discapacidad | CONADIS | El D.S. 016-2020-PCM lista en la PIDE un servicio de "consulta de personas con discapacidad" | Confirmar inscripción y grado severo |
| Universitario | SUNEDU | En la PIDE figuran consultas de universidades y programas autorizados; no se encontró un servicio público para comprobar un carné concreto | Verificar el carné; si no hay servicio, revisión manual |
| Instituto superior / escolar | MINEDU | Emite el carné de educación superior; no se confirmó un servicio de consulta | Adaptador simulado y revisión manual |

**Limitación principal:** la PIDE es para entidades públicas. Una aplicación privada no puede consultar RENIEC ni CONADIS por su cuenta. En un despliegue real haría falta un convenio con la ATU, que sí es una entidad pública, o que MoviWallet funcione como servicio de la propia ATU. El catálogo vigente de servicios de la PIDE lo publica la PCM y se debe revisar antes de diseñar la integración real.

**Decisión para el PMV:** un módulo `eligibility` en el backend con un adaptador por fuente (`ReniecAdapter`, `SuneduAdapter`, `MineduAdapter`, `ConadisAdapter`). En el PMV todos devuelven respuestas simuladas a partir de datos de prueba: confirmado, negado, vencido o sin respuesta. Cambiar a un servicio real solo cambia el adaptador, no el flujo.

**Protección de datos (Ley 29733):** la condición de discapacidad es un dato de salud y por tanto sensible. MoviWallet guarda solo el segmento, la fuente, el resultado y la fecha de vigencia; nunca el diagnóstico ni la imagen del certificado después de la revisión. El usuario acepta explícitamente el tratamiento antes de solicitar el beneficio.

## 4. Arquitectura

```mermaid
flowchart LR
    subgraph Clientes
        P["App pasajero<br/>Kotlin · Compose<br/>HCE + Keystore"]
        L["App lector<br/>Android · modo lector NFC"]
        A["Panel admin<br/>Next.js · rol admin"]
    end

    subgraph Backend["Backend único (NestJS) · HTTPS"]
        AUTH[auth]
        ELIG["eligibility<br/>segmentos y beneficios"]
        WAL[wallets]
        TOP[topups]
        FARE["fares<br/>tarifa por segmento"]
        TRIP[trips]
        CRED[credentials]
        ADM[admin]
    end

    DB[("PostgreSQL")]

    subgraph Externos["Fuentes externas (simuladas en el PMV)"]
        RENIEC[RENIEC]
        SUNEDU[SUNEDU]
        MINEDU[MINEDU]
        CONADIS[CONADIS]
        BANCO[Banco de recargas]
    end

    P -- "NFC: desafío firmado" --> L
    P --> AUTH & WAL & TOP & ELIG
    L --> TRIP
    A --> ADM
    TRIP --> FARE --> ELIG
    TRIP --> WAL
    TRIP --> CRED
    TOP --> BANCO
    ELIG -. "PIDE / convenio" .-> RENIEC & SUNEDU & MINEDU & CONADIS
    ADM --> ELIG
    AUTH & WAL & TOP & TRIP & CRED & ELIG & ADM --> DB
```

Cambio frente a la versión anterior: se agrega el módulo **eligibility** con sus fuentes externas, y `fares` ya no recibe un perfil enviado por la app, sino que consulta el beneficio vigente del usuario.

## 5. Flujo de registro y validación

```mermaid
sequenceDiagram
    actor U as Pasajero
    participant App as App pasajero
    participant API as Backend
    participant E as eligibility
    participant F as Fuente (RENIEC / SUNEDU / MINEDU / CONADIS)
    participant Adm as Panel admin

    U->>App: Registro (correo, contraseña, DNI)
    App->>API: POST /auth/register
    API->>E: validar identidad
    E->>F: consulta RENIEC (simulada)
    F-->>E: DNI válido
    API-->>App: cuenta creada · segmento Regular
    U->>App: Solicitar beneficio (universitario, escolar o discapacidad) y aceptar tratamiento de datos
    App->>API: POST /eligibility/requests
    API->>E: estado Pendiente
    E->>F: consulta a la fuente del segmento
    alt La fuente confirma
        F-->>E: vigente hasta AAAA-MM-DD
        E-->>App: Verificado · nueva tarifa
    else La fuente niega
        F-->>E: no registrado
        E-->>App: Rechazado · sigue tarifa regular
    else Sin respuesta o sin servicio
        E->>Adm: caso en revisión manual
        Adm->>E: aprueba o rechaza
        E-->>App: Verificado o Rechazado
    end
```

## 6. Flujo de pago con segmento

```mermaid
sequenceDiagram
    actor U as Pasajero
    participant App as App pasajero (HCE)
    participant L as App lector
    participant API as Backend (trips)
    participant E as eligibility
    participant DB as PostgreSQL

    L->>API: POST /reader/challenges
    API-->>L: desafío (expira en 30 s)
    U->>L: Acerca el teléfono
    L->>App: desafío por NFC
    App-->>L: credencial + firma (Keystore)
    L->>API: POST /taps (Idempotency-Key)
    API->>API: valida firma, expiración y revocación
    API->>E: beneficio vigente a esta hora
    E-->>API: segmento (Regular / 50 % / pase libre)
    API->>DB: transacción: bloquea billetera, calcula tarifa y transbordo, debita y registra viaje
    alt Autorizado
        API-->>L: autorizado · importe · saldo
        L-->>U: pase abierto
    else Saldo insuficiente, credencial inválida o lectura repetida
        API-->>L: rechazo sin débito
    end
```

Con pase libre el viaje también pasa por la transacción (importe S/ 0.00): se valida la credencial y queda registrado, aunque el saldo no cambie.

## 7. Cambios en datos y API

- `users`: se elimina el perfil elegido por el usuario.
- Nueva tabla `benefits`: `user_id`, `segment` (UNIVERSITARIO, ESCOLAR, DISCAPACIDAD_SEVERA), `source`, `status`, `valid_until`, `verified_at`, `reviewed_by`, `consent_at`.
- `fare_rules`: factor por segmento y operador, con franja horaria opcional.
- `trips`: guarda el segmento aplicado y el importe subsidiado, para reportar por operador.
- Nuevos endpoints: `POST /api/v1/eligibility/requests`, `GET /api/v1/eligibility/me`, `GET /api/v1/admin/eligibility/pending`, `PATCH /api/v1/admin/eligibility/:id`.

## 8. Pruebas de aceptación nuevas

| ID | Prueba | Resultado esperado |
|---|---|---|
| A19 | Persona con discapacidad severa verificada viaja en A y luego en B | Dos viajes registrados por S/ 0.00; saldo sin cambios |
| A20 | Beneficio universitario vencido | Se cobra tarifa regular |
| A21 | Solicitud sin respuesta de la fuente | Queda en revisión manual; mientras tanto, tarifa regular |
| A22 | Universitario fuera de la franja de 5:00 a 24:00 | Se cobra tarifa regular |
| A23 | La app envía un segmento distinto al verificado | El servidor lo ignora y usa el beneficio registrado |

## Fuentes

- [Ley 30412 (texto consolidado), Congreso de la República](https://leyes.congreso.gob.pe/Documentos/ExpVirPal/Texto_Consolidado/30412-TXM.pdf)
- [CONADIS: beneficios del carné y cómo obtenerlo](https://www.gob.pe/institucion/conadis/noticias/569201-tienes-discapacidad-conoce-los-beneficios-del-carne-del-conadis-y-como-obtenerlo)
- [MTC insta a respetar el pase libre de personas con discapacidad severa (El Peruano)](https://www.elperuano.pe/noticia/211127-mtc-insta-a-respetar-el-pase-libre-de-las-personas-con-discapacidad-severa-en-el-transporte-publico)
- [Congreso: propuesta de pase libre para discapacidad moderada](https://comunicaciones.congreso.gob.pe/noticias/amplian-beneficio-del-pase-libre-en-transporte-publico-a-personas-con-discapacidad-moderada)
- [SUNEDU: Tu medio pasaje vale](https://www.gob.pe/institucion/sunedu/campa%C3%B1as/123203-tu-medio-pasaje-vale)
- [ATU: tarjeta preferencial para medio pasaje](https://www.gob.pe/institucion/atu/noticias/1359069-atu-como-obtener-o-renovar-la-tarjeta-del-metropolitano-o-lima-pass-para-acceder-al-medio-pasaje)
- [Plataforma de Interoperabilidad del Estado (PIDE)](https://www.gob.pe/741-plataforma-de-interoperabilidad-del-estado-pide)
- [PCM: catálogo de servicios de la PIDE](https://www.gob.pe/institucion/pcm/informes-publicaciones/305761-catalogo-de-servicios-de-la-pide)
- [Decreto Supremo 016-2020-PCM](https://img.lpderecho.pe/wp-content/uploads/2020/02/Decreto-Supremo-16-2020-LP.pdf)
