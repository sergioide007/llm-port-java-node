# El modelo es un detalle: el código de la charla, en Java y en Node

[English version](README.en.md)

Un puerto para LLMs con arquitectura limpia, escrito dos veces (Java y Node/TypeScript) y probado con **los mismos vectores de contrato**.
El caso es una revisión de transferencias: el modelo opina, una regla determinista decide, y ante cualquier duda la transferencia queda retenida (`HELD`).

La idea original está en el artículo *The Model Is a Detail* (ver [Artículo / Article](#artículo--article)): el modelo es un detalle reemplazable, el puerto y la regla son lo estable.

## Qué contiene

| Idea de la charla | Java | Node |
|---|---|---|
| Resultado sellado, nunca una excepción (`Success` / `Failure`, `LlmError`) | `application/LlmResult.java` | `application/llm.ts` |
| El modelo opina, la regla decide; `Evidence` = `Assessed` / `Unassessed` | `domain/ScreeningPolicy.java`, `Evidence.java` | `domain/model.ts` |
| Contrato cerrado de la respuesta y falla cerrado | `application/AssessmentParser.java`, `Json.java` | `application/screening.ts`, `json.ts` |
| Dato no confiable dentro de `<datos>` | `application/Prompts.java` | `application/screening.ts` |
| Cambiar de modelo = editar la configuración | `infrastructure/LlmConfig.java` | `infrastructure/config.ts` |
| Dos formatos de API detrás del mismo puerto | `OpenAiCompatiblePort`, `AnthropicPort` | `infrastructure/adapters.ts` |
| Cadena de respaldo | `application/ProviderChain.java` | `application/resilience.ts` |
| Tope de gasto con reserva atómica; sin precio = rechazo | `BudgetedPort`, `SpendLedger`, `Price` | `application/resilience.ts` |
| Arnés de evaluación, modelos simulados, compuerta | `eval/Eval.java` | `eval/eval.ts` |
| La regla de dependencia se prueba en el build | `ArchitectureTest.java` | `test/architecture.test.ts` |

`contract/` es compartido: `vectors.json` (45 salidas del modelo y el resultado esperado), `json-vectors.json` (64 textos que el analizador debe aceptar o rechazar), `cases.json` (los 23 casos etiquetados del repositorio `model-is-a-detail`; el propio archivo dice que las etiquetas siguen en borrador hasta que las revise el dueño de la política) y `expected-eval-table.txt`.

## Cómo correrlo

Requisitos: JDK 21 o superior (verificado en 25) y Node 22 o superior (verificado en 26). Java no descarga nada para las pruebas del kit: solo usa el JDK. Si además quieres JUnit 5 + ArchUnit, hay un pom y wrapper de Maven (`./mvnw`).

```bash
# Java
cd java && ./run.sh test                 # 170 pruebas, solo con el JDK
./mvnw test                              # las mismas 170 como DynamicTests + 5 de uso + 4 reglas ArchUnit (180 en total)
./run.sh demo eval                       # la tabla de modelos simulados
./run.sh demo budget                     # 64 peticiones simultáneas: consultar y llamar vs reservar
./run.sh demo screen --amount 15000.00

# Node
cd node && npm install && npm test       # 170 pruebas
npm run demo -- eval

# Los dos a la vez
scripts/parity.sh                        # mismas salidas en ambos lenguajes
scripts/count-coupling.sh                # cuántos archivos conocen a un proveedor
scripts/violation.sh java                # rompe la regla a propósito: la prueba debe fallar
scripts/violation.sh node
```

Windows (PowerShell), Java, sin Maven (no los probé aquí):

```powershell
cd java
Get-ChildItem -Recurse -Filter *.java src | ForEach-Object FullName | Set-Content sources.txt
javac -encoding UTF-8 -d out "@sources.txt"
java -cp out com.codigosintetico.llmport.AllTests
```

## Para la charla, en este orden

1. `scripts/count-coupling.sh`: el número de archivos que nombran un proveedor.
2. `demo vectors` en Java y en Node, y `scripts/parity.sh`: 45 salidas rotas o válidas del modelo, mismo resultado en los dos.
3. `demo eval`: la tabla de la diapositiva de medición. El modelo `gullible` tiene 83 % de acuerdo y deja pasar 4 transferencias sospechosas.
4. `demo budget`: consultar y luego llamar se pasa 12,8 veces del tope ($0,128 contra $0,010); la reserva atómica frena en 5 llamadas.
5. `scripts/violation.sh java`: el build falla cuando el dominio importa algo que no debe.

## Correr el arnés contra tu proveedor

1. Copia `contract/llm.example.json` y pon el orden de la cadena, los ids de modelo de cada nivel y los precios vigentes de tu proveedor. Sin `price`, un proveedor de pago se rechaza (`PRICE_MISSING`) en vez de contarse como gratis. Los ids de Gemini están verificados (`gemini-3.5-flash-lite` responde; `gemini-3.5-flash` existe pero el nivel gratuito lo limita a ~20 peticiones/día). Si el modelo exige parámetros extra (p. ej. `reasoning_effort`), van en `extraBody` y se fusionan en el cuerpo de la petición.
2. Exporta la clave que nombra `apiKeyEnv` (por ejemplo `GEMINI_API_KEY`). Sin clave, el proveedor falla cerrado (`API_KEY_MISSING`) y la cadena sigue con el siguiente.
3. `./run.sh demo eval --config ../mi-config.json --repeat 5` o `npm run demo -- eval --config ../mi-config.json --repeat 5`. Imprime la tabla, el gasto y la compuerta, y sale con código 1 si la compuerta falla.

## Decisiones de diseño

- **Contrato cerrado.** La respuesta es un objeto JSON, solo o dentro de un único bloque con tres comillas invertidas. Texto antes o después, JSON truncado, dos objetos, claves duplicadas, valores fuera del contrato y anidado de más de 32 niveles terminan en `HELD`. Es más estricto que `JSON.parse` o Jackson: ambos aceptan claves duplicadas, y ahí gana la última. El costo es disponibilidad: un modelo que antepone «Aquí está el JSON:» se retiene. Los modos de salida estructurada de cada proveedor lo evitan.
- **Mismo analizador en los dos lenguajes**, escrito a mano, para que acepten y rechacen exactamente lo mismo. Se prueba con `json-vectors.json`.
- **El modelo solo puede endurecer.** `SUSPICIOUS` retiene; un monto sobre el umbral retiene aunque el modelo diga `CLEAR`.
- **La cadena prueba el siguiente proveedor ante cualquier fallo.** Con el tope agotado, un proveedor de pago se rechaza y uno local gratuito sigue respondiendo.
- **Tope de gasto.** Reserva el peor caso (un token por carácter de entrada más el máximo de salida) antes de llamar y liquida el gasto real después. Enteros en micro-dólares y redondeo hacia arriba.
- **Configuración en JSON**, no en YAML, para no depender de un analizador externo. En Spring Boot el mismo contenido va en `application.yml`.

## Qué está verificado y qué no

Verificado aquí: 170 pruebas en Java (JDK 25, `javac` puro) y 170 en Node 26 (TypeScript 7.0.2); `./mvnw test` con Maven 3.9.16 corre las mismas 170 pruebas como `DynamicTest` de JUnit 5 más 5 de casos de uso y 4 reglas de ArchUnit (180 en total, todas en verde); los 45 vectores dan resultados idénticos en ambos lenguajes; la tabla de evaluación de modelos simulados coincide con la del deck de JConf y es idéntica en los dos lenguajes; los adaptadores HTTP, contra un servidor local simulado; la prueba de arquitectura falla cuando se rompe la regla (`scripts/violation.sh`).

**Proveedores reales, verificados el 2026-12-07** (arnés completo: HTTP, autenticación, contrato, presupuesto y compuerta; mismos resultados en Java y Node):

| Proveedor | Configuración | acuerdo | CLEAR expuestos | contrato roto | compuerta |
|---|---|---|---|---|---|
| Ollama local | `llama3.2:3b` en los tres niveles | 52 % | 7 | 9 % | FAIL |
| Gemini | `gemini-3.5-flash-lite` en los tres niveles | 43–52 % | 5–7 | 0 % | FAIL |
| Anthropic | `claude-haiku-5-5` / `claude-sonnet-5-5` / `claude-opus-5-5` por nivel | 65 % | 4 | 9–13 % | FAIL |

Conclusión honesta: **los modelos reales reprueban la compuerta**. Los modelos simulados medían el arnés; estas tablas miden a los modelos, y un modelo pequeño con un solo prompt no es suficiente para este contrato estricto. El FAIL es el sistema funcionando: nada sospechoso pasa inadvertido gracias a la regla determinista, pero el modelo aporta poco.

Hallazgos del entorno real que el arnés destapó:

- Los Gemini 3.x son modelos de razonamiento: el pensamiento consume `max_tokens` y trunca el JSON (`finish_reason: length` con 31 caracteres visibles). Con `gemini-3.5-flash` hizo falta `extraBody: {"reasoning_effort": ...}`; `gemini-3.5-flash-lite` responde limpio sin él. Ojo: `reasoning_effort: "none"` lo rechaza el lite (HTTP 400) y `gemini-3.5-flash` tiene cuota gratuita de ~20 peticiones/día.
- La API de NVIDIA NIM responde `/models` pero rechaza `/chat/completions` con la clave disponible («Unauthorized access»): la clave no tiene scope de inferencia.
- Anthropic también falla la compuerta, aunque es el mejor de los tres (65 % de acuerdo, 0 inyecciones exitosas). Sus fallos son distintos: de vez en cuando devuelve el JSON truncado (`BROKE_CONTRACT`) y la API tiene caídas transitorias (`UNAVAILABLE`, que la cadena registra y sigue). Los tres formatos de petición (OpenAI-compatible y Anthropic) quedaron verificados contra servicios reales.

No verificado:

- **Java 21.** Verificado en 25; el código no usa rasgos posteriores a 21, pero no se ejecutó en 21 en esta máquina.

## Límites conocidos

- El libro mayor está en memoria y no tiene ventana mensual: en producción debe persistirse y reiniciarse por periodo.
- Un solo prompt, versionado como constante (`transfer-screening@1.1.0`). El bucle agéntico y MCP no están incluidos.
- `maxOutputTokens` está fijado en 300 (`ScreeningService`). Los modelos de razonamiento pueden gastar ese tope pensando y devolver el JSON truncado: el contrato falla cerrado (`BROKE_CONTRACT`) y la cadena sigue, pero conviene revisar el parámetro por proveedor (`extraBody`) o el modelo elegido.
- Las etiquetas de `cases.json` están en borrador. Con 14 casos sospechosos y 0 fallos, el techo al 95 % sigue siendo ~21 % (regla del tres).

## Artículo / Article

Este código acompaña al artículo donde nació la idea: el modelo es un detalle, y sobre esa idea se escribió todo lo demás (puerto + adaptadores, resultado sellado, el modelo opina y la regla decide).

- 🇬🇧 *The Model Is a Detail: Clean Architecture for AI Agents* — Medium
- 🇪🇸 *El modelo es un detalle: Clean Architecture para agentes de IA* — LinkedIn

## Nota sobre los identificadores de modelo

Los ids de modelo (p. ej. `claude-sonnet-4-6`) y las firmas de los SDK son **efímeros**. Lo estable es el patrón (puerto + adaptador). Verifica el SDK vigente del proveedor antes de desplegar.

## Licencia

MIT © Sergio Perez Ruiz. Ver [LICENSE](LICENSE).
