# AQ-Helper 1.1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Lista compacta con iconos, estados dentro del HUD de la material list de Litematica, búsqueda libre de items y una ventana con tres pestañas.

**Architecture:** El servidor solo cambia el paquete de resultados: manda cuánto hay en cada hall (protocolo 2). Estados, orden, elección del sitio, filtro de texto, opciones y convivencia de las dos búsquedas son clases puras en `common/`. El cliente las pinta en dos sitios: el panel propio, en una malla guardada, y las filas de Litematica, con un mixin que alarga el nombre de cada material.

**Tech Stack:** Java 17, Minecraft 1.20.1, Yarn 1.20.1+build.10, fabric-loom 1.10.5, Fabric loader 0.19.3 (mínimo declarado 0.14.21, no cambia), MixinExtras (incluido en el loader), Fabric API 0.92.9+1.20.1, Litematica 0.15.4, malilib 0.16.3, JUnit 5.10.2.

**Spec:** `docs/superpowers/specs/2026-12-27-ui-y-busqueda-design.md`, que amplía `2026-12-26-aq-helper-design.md`.

## Global Constraints

- Rutas relativas a la raíz. `J/` = `src/main/java/com/judamar/aqhelper/`, `T/` = `src/test/java/com/judamar/aqhelper/`, `G/` = `src/gametest/java/com/judamar/aqhelper/gametest/`, `es_es.json` = `src/main/resources/assets/aqhelper/lang/es_es.json`.
- Gradle: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew <tarea>`. Nunca dos builds a la vez y nunca parar procesos que no hayas iniciado.
- `J/common/` no importa clases de cliente ni de `server/`, ni usa `Registries`: los items son ids de texto. `net.minecraft.util.Formatting` sí se puede usar.
- `fi.dy.masa.*` solo se importa en `LitematicaBridge` y en `J/client/litematica/mixin/`.
- Los mixins de Litematica siguen en `aqhelper.litematica.mixins.json`, con `"required": false` y `defaultRequire: 0`. Si uno falla, el juego arranca igual.
- Textos en español en `es_es.json`, con su clave en `J/common/model/Msg.java`. `en_us.json` lo genera el build: no se crea.
- Colores: `Formatting.GREEN`, `GOLD`, `YELLOW`, `RED` y `GRAY`. Los dos primeros son los de las cajas del mundo.
- Topes: 0,2 ms por frame con 500 cajas, 12 etiquetas y 15 iconos; 0,02 ms lo añadido a Litematica; nada con el render apagado; nada nuevo por tick en el servidor.
- Sin dependencias nuevas ni opciones que no estén en la spec.
- Commits locales, sin push. Cada mensaje termina con `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Ni rutas locales ni correos en el repo.
- `mod_version` solo cambia en la Tarea 8.
- Quien implementa no ve el juego. Los apartados **Mirar** los comprueba el coordinador; déjalos sin marcar y dilo en el informe.

## Decisiones

| Tema | Decisión | Razón |
|---|---|---|
| Búsqueda libre y lista | `ActiveSearch` guarda la lista y, encima, los ids de la libre. Todo pregunta por "lo activo", salvo el descuento, que siempre usa la lista | La lista no se toca, así que vuelve como estaba |
| ¿Dibujó Litematica los estados? | Cada fila con estado marca un aviso; el panel propio lo lee y lo borra al dibujarse | No depende de qué HUD se dibuja antes; como mucho hay un frame de retraso al cambiar |
| Textos para Litematica | `Map<Item, String>` rehecho solo si cambia `ClientSearch.version()` o el idioma | Cada llamada es una consulta al mapa y una concatenación |
| Iconos del panel | En la malla desde el principio | La 1.0 ya gasta 0,18 de los 0,2 ms |
| Cuadrícula en 320x240 | Celdas de 18 px, filas enteras y rueda: 16 columnas por 8 filas. Con `drawItem`, solo las visibles | Cabe entera, y la ventana no está bajo el tope del HUD |
| Cambio de tamaño | `init()` rehace los widgets; texto, elegidos y desplazamiento son campos y siguen | Es lo que ya hace `ZonesScreen` con el nombre |
| Desconexión | Minecraft cambia la pantalla y `ClientSearch.reset()` borra la búsqueda libre. Con `searchProblem()` no nulo, la pestaña no envía nada | La ventana no guarda nada del mundo |
| Pestañas | Tres `Screen` que comparten un mapa, con tres botones arriba | La lista de zonas no es un `ClickableWidget` y no entra en las pestañas de vanilla |
| Mixin | `@WrapOperation`, aplicado solo si `mixinextras` está cargado (loader 0.15 o más nuevo) | Recibe el `ItemStack` y se encadena con otros mods; un `@Redirect` no. Sin MixinExtras sale el panel propio, y el servidor no tiene que actualizar su loader |

Qué pide cada consumidor desde la Tarea 6:

| Consumidor | Pide |
|---|---|
| `BoxRenderer` | `rendering()`, `ids()`, `wanted(id)`, `result()` |
| `SlotHighlighter` | `rendering()`, `wanted(id)` |
| `MaterialHud` | `rendering()`, `isFree()`, `ids()` o `progress()`, `result()` |
| `LitematicaHud` | `rendering()`, `!isFree()`, `progress()`, `result()` |
| `WithdrawWatcher` | `progress()`: la lista, también en pausa. No cambia |
| Tecla | `hasSearch()`, `rendering()`, `setRendering()` |

## Review Focus

1. El Info HUD se apaga, o Litematica enseña otra lista: el panel propio vuelve (Tarea 4, `ListOverlayTest`).
2. Se saca material durante una búsqueda libre: la lista lo descuenta y vuelve encendida o apagada, como estaba (Tarea 6, `ActiveSearchTest`).
3. El RESTOCK queda debajo de la fila 15: el resumen lo cuenta (Tarea 2, `hiddenRestockIsCounted`).
4. Un paquete nombra un hall que no existe: se rechaza al leerlo y no rompe el dibujo (Tarea 1, `aHallThatIsNotNamedIsRejected`).
5. Se eligen más de 512 items, o Enter sin elegidos ni resultados: no se envía una búsqueda que el servidor rechazaría (Tarea 7, `ItemPickerTest`).

---

### Task 1: Cantidad por hall (protocolo 2)

**Files:**
- Modify: `J/common/net/ResultPacket.java`, `J/common/net/Protocol.java`, `J/common/search/ResultsBuilder.java`, `J/common/search/HudRows.java` (solo `label`)
- Test: `T/common/search/ResultsBuilderTest.java`, `T/common/net/SearchPacketsTest.java`, `T/common/search/HudRowsTest.java`, `G/SearchManagerGameTest.java`

**Interfaces:**
- Produces: `record ResultPacket.HallAmount(int index, long amount)`; `record ResultPacket.Total(long hallLoose, long hallNested, long bulk, int hallContainers, List<HallAmount> halls)`, con solo los halls que tienen algo, en el orden de `hallNames`; `Protocol.VERSION = 2`.
- Se rompen al compilar: `ResultsBuilder.build`, `HudRows.label`, los `new Total(...)` de los tres tests unitarios. `HandshakeTest` usa literales y no cambia.

- [ ] **Step 1: Tests que fallan**

```java
// ResultsBuilderTest: en hallsAddUpAcrossDimensions el último campo es List.of(new HallAmount(0, 100), new HallAmount(1, 50))
@Test void looseAndNestedAddUpPerHall() {
    ResultPacket result = build(List.of(record(NETHER, 1, 1, 5, 7), record(OW, 1, 1, 1, 2), record(OW, 3, 1, 0, 4)), 0);
    assertEquals(List.of(new HallAmount(0, 7), new HallAmount(1, 12)), result.totals().get(0).halls());
}

// SearchPacketsTest: la ida y vuelta usa HallAmount; worstCaseResultFitsInOnePacket pasa a 9 halls en nombres y en cada total
@Test void aHallThatIsNotNamedIsRejected() {
    var none = new Progress(0, 0, 0);
    var total = new ResultPacket.Total(1, 0, 0, 1, List.of(new HallAmount(1, 1)));
    new ResultPacket(3, "minecraft:overworld", false, none, none, List.of("Norte"), List.of(total), List.of()).write(buf);
    assertThrows(IllegalArgumentException.class, () -> ResultPacket.read(buf));
}
```

En `HudRowsTest`, los helpers `hall(...)` y `only(...)` pasan de índices a `HallAmount(i, loose + nested)`. Sus aserciones no cambian en esta tarea.

- [ ] **Step 2: Test de juego** `everyHallReportsItsAmount`, lote `aq_search_halls`: `setup.zones` con dos halls de un bloque, "Norte" en `CHEST` (5 de piedra) y "Sur" en `(5, 2, 5)`, un barril con 7.

```java
context.assertTrue(setup.sent() != null && setup.sent().hallNames().equals(List.of("Norte", "Sur"))
        && setup.sent().totals().get(0).halls().equals(List.of(new HallAmount(0, 5), new HallAmount(1, 7))),
        "cantidades por hall: " + setup.sent());
```

- [ ] **Step 3: Ejecutar** `./gradlew test`. Expected: FAIL de compilación, falta `HallAmount`.
- [ ] **Step 4: Implementar.**
  - `ResultsBuilder.Sum.halls` pasa a `TreeMap<Integer, Long>` y suma `count.total()`.
  - `ResultPacket.write` escribe `varint index` y `varlong amount` por hall.
  - `ResultPacket.read` lee primero a variables locales y lanza `IllegalArgumentException("hall index " + index)` si el índice no está en `hallNames`. El receptor de `AqHelperClient` ya registra e ignora un paquete ilegible.
  - `HudRows.label` usa `HallAmount.index()`.
- [ ] **Step 5: Ejecutar** `./gradlew test` y después `./gradlew runGametest`. Expected: PASS los dos.
- [ ] **Step 6: Commit** `feat: send the amount held by each hall`

---

### Task 2: Estados, sitio, orden y resumen

**Files:**
- Create: `J/common/search/HallPlace.java`, `T/common/search/HallPlaceTest.java`
- Modify: `J/common/search/HudRows.java`, `J/client/hud/MaterialHud.java`, `J/common/model/Msg.java`, `es_es.json`
- Test: `T/common/search/HudRowsTest.java` (se reescribe)

**Interfaces:**
- Consumes: `ResultPacket.HallAmount` (Tarea 1); `MaterialStatus.of`, sin cambios.
- Produces:
  - `record HallPlace(int hall, int more)`; `static HallPlace of(List<HallAmount> halls, long needed)`, con `halls` no vacía
  - `enum HudRows.Group { HALL, RESTOCK, UNREAD, NONE, DONE }`
  - `record HudRows.Status(Group group, Formatting color, String key, List<Object> args)`
  - `record HudRows.Row(String itemId, long amount, Status status)`
  - `record HudRows.Panel(List<Row> rows, int hidden, int hiddenRestock, int none)`
  - `static Map<String, Status> HudRows.states(SearchProgress, @Nullable ResultPacket)`: todos los ids, también los recogidos (`DONE`)
  - `static Panel HudRows.list(SearchProgress, @Nullable ResultPacket)`
  - `static int HudRows.readPercent(@Nullable ResultPacket)`: 0 sin respuesta, 100 si no queda nada pendiente
- Se rompe: `MaterialHud.rebuild`, el único que usa `HudRows.build` y `Row.remaining`. `BoxRenderer` usa `Msg.HUD_MORE`, que se queda.

- [ ] **Step 1: Tests que fallan**

```java
// HallPlaceTest; halls(a, b, c) da los índices 0, 1, 2
@Test void theFirstHallThatIsEnoughWins()       { assertEquals(new HallPlace(1, 0), HallPlace.of(halls(10, 70, 500), 64)); }
@Test void otherwiseTheBiggestAndHowManyMore()  { assertEquals(new HallPlace(2, 1), HallPlace.of(halls(30, 10, 50), 64)); }
@Test void withoutALimitEveryHallCounts()       { assertEquals(new HallPlace(2, 2), HallPlace.of(halls(30, 10, 50), Long.MAX_VALUE)); }
@Test void tiesKeepTheZoneOrder()               { assertEquals(new HallPlace(0, 1), HallPlace.of(halls(40, 40), 64)); }

// HudRowsTest.eachStateHasItsTextAndColour: un hall, faltan 128; total(loose, nested, bulk, containers)
assertStatus(GREEN,  Msg.HUD_CHEST,   List.of(),    total(128, 0, 0, 1), FULL);
assertStatus(GREEN,  Msg.HUD_CHESTS,  List.of(6),   total(1, 200, 0, 6), FULL);
assertStatus(GOLD,   Msg.HUD_CHESTS,  List.of(2),   total(0, 128, 0, 2), FULL);
assertStatus(YELLOW, Msg.HUD_RESTOCK, List.of(64L), total(64, 0, 500, 1), FULL);
assertStatus(RED,    Msg.HUD_ONLY,    List.of(64L), total(64, 0, 0, 1), FULL);
assertStatus(RED,    Msg.HUD_NONE,    List.of(),    total(0, 0, 0, 0), FULL);
assertStatus(GRAY,   Msg.HUD_READING, List.of(),    total(64, 0, 500, 1), new Progress(4, 2, 0));
assertStatus(GRAY,   Msg.HUD_UNREAD,  List.of(),    total(64, 0, 500, 1), new Progress(4, 3, 1));

// severalHallsNameThePlace: halls "hdd11" y "concretera", faltan 128
//   cantidades 100 y 500 -> HUD_PLACE ["concretera"];   100 y 60 -> HUD_PLACE_MORE ["hdd11", 1]
// aTotalWithoutHallsFallsBackToChests: dos nombres, hallLoose 128 y halls vacía -> HUD_CHEST, sin excepción

// orderFollowsTheState: d falta 900 y no hay; b 500, "solo"; c 300, restock; a 10, alcanza
assertEquals(List.of("m:b", "m:a", "m:c"), panel.rows().stream().map(Row::itemId).toList());
assertEquals(1, panel.none());

// hiddenRestockIsCounted: 16 materiales que alcanzan y 3 de restock
assertEquals(15, panel.rows().size()); assertEquals(4, panel.hidden()); assertEquals(3, panel.hiddenRestock());

// pickedMaterialsOnlyShowInTheStates: tras recordContainer(Map.of(), Map.of(STONE, 128L))
assertEquals(new Status(Group.DONE, GRAY, Msg.HUD_PICKED, List.of()), HudRows.states(p, result).get(STONE));
assertTrue(HudRows.list(p, result).rows().isEmpty());

// percentCoversBothTypes: null -> 0; (4,2,0) con (4,4,0) -> 75; (4,3,1) con (4,4,0) -> 100
```

- [ ] **Step 2: Ejecutar** `./gradlew test`. Expected: FAIL de compilación, falta `HallPlace`.
- [ ] **Step 3: Implementar `HallPlace.of`:** el primero que alcanza solo; si no hay, suma de mayor a menor (orden estable) hasta llegar y devuelve el mayor y cuántos más usó.
- [ ] **Step 4: Implementar `HudRows`.** Con menos de dos nombres de hall, o con `halls` vacía, se usan los textos de cofres. Orden: `Group` y después cantidad de más a menos. `list` parte de `states`, quita `DONE`, cuenta `NONE` y corta en `MAX_ROWS`.
- [ ] **Step 5: Textos.** Se borran `HUD_HALL_ONE`, `HUD_HALL_MANY`, `HUD_HALL_SHULKER` y `HUD_MISSING`, constante y texto.

| Constante | Clave (`aqhelper.hud.`) | Texto |
|---|---|---|
| `HUD_CHEST` / `HUD_CHESTS` | `chest` / `chests` | 1 cofre / %s cofres |
| `HUD_PLACE` / `HUD_PLACE_MORE` | `place` / `place_more` | %s / %s +%s |
| `HUD_RESTOCK` (cambia) | `restock` | RESTOCK %s |
| `HUD_RESTOCK_COUNT` | `restock_count` | RESTOCK: %s |
| `HUD_ONLY` | `only` | solo %s |
| `HUD_NONE` (cambia) | `none` | no hay |
| `HUD_READING` (cambia) | `reading` | leyendo |
| `HUD_PICKED` | `picked` | recogido |
| `HUD_NONE_ONE` / `HUD_NONE_MANY` | `none_one` / `none_many` | No hay: 1 material / No hay: %s materiales |
| `HUD_UNREADABLE` (cambia) | `unreadable` | chunks sin leer: %s |

- [ ] **Step 6: Adaptar `MaterialHud.rebuild`.** Cantidad alineada a la derecha y estado con `status.color().getColorValue()`. Debajo de las filas: `y N más`, con ` · RESTOCK: K` si `hiddenRestock > 0`; después la línea de `none`. `Todo recogido` solo si no hay filas y `none == 0`.
- [ ] **Step 7: Ejecutar** `./gradlew test`. Expected: PASS, con `LangKeysTest`.
- [ ] **Step 8: Commit** `feat: name only the place to go in each row`

**Mirar:** el panel con un hall y con varios; los colores; las tres filas del ejemplo de la spec; `No hay: 23 materiales`; que el panel sea claramente más estrecho que en la 1.0.

---

### Task 3: Iconos, posición y archivo de opciones

**Files:**
- Create: `J/common/model/PanelPosition.java`, `J/common/storage/Options.java`, `J/client/ClientOptions.java`, `T/common/model/PanelPositionTest.java`, `T/common/storage/OptionsTest.java`
- Modify: `J/client/hud/MaterialHud.java`, `J/common/model/Msg.java`, `es_es.json`

**Interfaces:**
- Consumes: `HudRows.Panel` (Tarea 2), `AtomicFile.write`.
- Produces:
  - `enum PanelPosition { TOP_LEFT, LEFT, BOTTOM_LEFT, TOP_RIGHT, RIGHT, BOTTOM_RIGHT }` con `String key()`, `int x(int window, int panel)`, `int y(int window, int panel)`
  - `record Options(boolean listInLitematica, PanelPosition position)`: `DEFAULT = (true, LEFT)`, `static Options load(Path)`, `void save(Path) throws IOException`
  - `static Options ClientOptions.get()`, `static void ClientOptions.set(Options)`

- [ ] **Step 1: Tests que fallan**

```java
// PanelPositionTest
assertEquals(0, LEFT.x(320, 100)); assertEquals(220, RIGHT.x(320, 100));
assertEquals(List.of(0, 70, 140), Stream.of(TOP_RIGHT, RIGHT, BOTTOM_RIGHT).map(p -> p.y(240, 100)).toList());
assertEquals(0, BOTTOM_LEFT.y(90, 100));

// OptionsTest, file = dir.resolve("aqhelper/options.json")
@Test void missingFileIsTheDefault()  { assertEquals(Options.DEFAULT, Options.load(file)); }
@Test void savedOptionsComeBack()     { var o = new Options(false, BOTTOM_RIGHT); o.save(file); assertEquals(o, Options.load(file)); }
@Test void unreadableFileIsIgnored()  { write("{roto"); assertEquals(Options.DEFAULT, Options.load(file)); assertTrue(Files.exists(file)); }
@Test void unknownPositionIsIgnored() { write("{\"listInLitematica\":false,\"position\":\"MIDDLE\"}"); assertEquals(Options.DEFAULT, Options.load(file)); }
```

- [ ] **Step 2: Ejecutar** `./gradlew test`. Expected: FAIL de compilación.
- [ ] **Step 3: Implementar.**
  - `Options.load` captura `IOException | RuntimeException`, avisa en el log y devuelve `DEFAULT`; no aparta el archivo.
  - `ClientOptions` usa `config/aqhelper/options.json`. Si guardar falla, avisa en el log como `ClientSearch.progressChanged`.
  - Claves `aqhelper.option.position.*`: arriba a la izquierda, a la izquierda, abajo a la izquierda, arriba a la derecha, a la derecha, abajo a la derecha.
- [ ] **Step 4: Iconos en la malla.** `Mesh` gana `boolean flat`. El `try/finally` de `upload` pasa a `batch(boolean flat, Consumer<VertexConsumerProvider> drawing)`, llamado tres veces: fondo y texto, iconos con volumen (`isSideLit()`) e iconos planos. Las mallas planas se dibujan entre `DiffuseLighting.disableGuiDepthLighting()` y `enableGuiDepthLighting()`. En los dos lotes de iconos, `builder.setSorter(VertexSorter.BY_Z)` antes de `end()`, para que se vea el interior de los bloques translúcidos.

```java
// las transformaciones de DrawContext.drawItem, con ICON en vez de 16
MatrixStack matrices = new MatrixStack();
matrices.translate(x + ICON / 2f, y + ICON / 2f, 150);
matrices.multiplyPositionMatrix(new Matrix4f().scaling(1, -1, 1));
matrices.scale(ICON, ICON, ICON);
items.renderItem(stack, ModelTransformationMode.GUI, false, matrices, collect,
        LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, model);
```

- [ ] **Step 5: Medidas y posición.** `ROW = 12`, `ICON = 10`; las líneas sin icono siguen en 10. La escala es `min(1, ancho / width, alto / height)`: con 15 filas el panel no cabe en 240 px y la 1.0 solo miraba el ancho. La posición se lee en cada frame de `ClientOptions.get()` y solo cambia la traslación, sin rehacer la malla.
- [ ] **Step 6: Ejecutar** `./gradlew build`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 7: Commit** `feat: add icons and a position to the list panel`

**Mirar:** iconos planos, bloques, cofre, shulker, estandarte, cristal, slime y un item con brillo, comparados con el inventario; las seis posiciones editando el archivo; 320x240 con 15 filas; chat, tooltip y pantallas por encima; recarga de recursos; con Sodium, Iris y Accelerated Rendering. Medir `perf hud` y `perf boxes`.

---

### Task 4: Estados dentro del HUD de Litematica

**Files:**
- Create: `J/common/search/ListOverlay.java`, `J/client/litematica/LitematicaHud.java`, `J/client/litematica/mixin/MaterialListHudRendererMixin.java`, `T/common/search/ListOverlayTest.java`
- Modify: `src/main/resources/aqhelper.litematica.mixins.json`, `J/client/litematica/LitematicaMixinPlugin.java`, `J/client/hud/MaterialHud.java`

**Interfaces:**
- Consumes: `HudRows.states`, `HudRows.readPercent`, `ClientOptions.get()`, `ClientSearch.{rendering, progress, result, version}`.
- Produces:
  - `final class ListOverlay<K>`: `void set(Map<K, String> states, String title)`, `boolean begin(@Nullable String searched, String drawing)`, `String row(K item)`, `String title()`, `boolean takeDrawn()`
  - `LitematicaHud`, sin importar `fi.dy.masa`, porque `MaterialHud` la usa también sin Litematica: `static void begin(String listName)`, `static Text row(ItemStack, Text name)`, `static String title()`, `static boolean takeDrawn()`

- [ ] **Step 1: Tests que fallan**

```java
// ListOverlayTest; overlay.set(Map.of("stone", " · no hay"), " · RESTOCK: 3")
@Test void anotherListGetsNothing() {
    assertFalse(overlay.begin("casa", "torre"));
    assertEquals("", overlay.row("stone")); assertEquals("", overlay.title()); assertFalse(overlay.takeDrawn());
}
@Test void thePanelComesBackWhenTheRowsStop() {
    assertTrue(overlay.begin("casa", "casa"));
    assertEquals(" · no hay", overlay.row("stone"));
    assertTrue(overlay.takeDrawn()); assertFalse(overlay.takeDrawn());
}
@Test void theTitleAloneDoesNotHideThePanel()     { overlay.begin("casa", "casa"); overlay.title(); assertFalse(overlay.takeDrawn()); }
@Test void aRowWithoutAStateStillCountsAsDrawn()  { overlay.begin("casa", "casa"); assertEquals("", overlay.row("dirt")); assertTrue(overlay.takeDrawn()); }
@Test void withoutASearchNothingIsAdded()         { assertFalse(overlay.begin(null, "casa")); assertEquals("", overlay.row("stone")); }
```

- [ ] **Step 2: Ejecutar** `./gradlew test`. Expected: FAIL de compilación, falta `ListOverlay`.
- [ ] **Step 3: Implementar `ListOverlay` y `LitematicaHud`.**
  - `begin` pasa como `searched` el nombre de la lista solo si la opción está puesta y el render encendido; si no, `null`. Si la lista coincide y cambió `ClientSearch.version()` o `Language.getInstance()`, rehace los textos.
  - Fila: `status.color() + " · " + texto`. Litematica usa `getString()`, que pierde los estilos, así que el color va como código `§`.
  - Título: `Formatting.RESET + " · "` y `leyendo 40 %`; con la lectura terminada, `RESTOCK: 3` si hay alguno; si no, nada.
  - `row` devuelve el mismo `Text` si no hay estado; si lo hay, `Text.literal(name.getString() + estado)`.
  - Con `PerfLog.ENABLED`, suma el tiempo de `begin`, `row` y `title` y lo anota por frame como `litematica hud`.
- [ ] **Step 4: El mixin**

```java
@Mixin(value = MaterialListHudRenderer.class, remap = false)
abstract class MaterialListHudRendererMixin {
    @Shadow @Final protected MaterialListBase materialList;

    @Inject(method = "render", at = @At("HEAD"))
    private void aqhelper$begin(CallbackInfoReturnable<Integer> info) {
        LitematicaHud.begin(materialList.getName());
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/item/ItemStack;getName()Lnet/minecraft/text/Text;"))
    private Text aqhelper$state(ItemStack stack, Operation<Text> name) {
        return LitematicaHud.row(stack, name.call(stack));
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lfi/dy/masa/malilib/util/StringUtils;translate(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String aqhelper$title(String key, Object[] args, Operation<String> translate) {
        String text = translate.call(key, args);
        return key.equals("litematica.gui.button.material_list") ? text + LitematicaHud.title() : text;
    }
}
```

- [ ] **Step 5: Conectar.** Añadir la clase al json de mixins; en `LitematicaMixinPlugin.shouldApplyMixin`, exigir además `isModLoaded("mixinextras")` para `MaterialListHudRendererMixin`; y en `MaterialHud.render`, justo después de comprobar `rendering()`: `if (LitematicaHud.takeDrawn()) return;`.
- [ ] **Step 6: Ejecutar** `./gradlew build`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 7: Comprobar el jar.** Con `defaultRequire: 0`, un refmap incompleto funciona en desarrollo y falla en silencio en el juego real.

```bash
unzip -p build/libs/aqhelper-*.jar aqhelper-refmap.json | grep -c method_7964              # 1 o más: ItemStack.getName
unzip -p build/libs/aqhelper-*.jar aqhelper.litematica.mixins.json | grep -c '"refmap"'    # 1
```

Si alguno da 0, para e informa. No añadas dependencias por tu cuenta.

- [ ] **Step 8: Commit** `feat: show the states inside Litematica's material list HUD`

**Mirar, con el jar de producción y TweakerMore, MasaGadget y Litemoretica del usuario:** arranca sin errores de mixin; filas y título como en la spec, sin que el título se salga del fondo; al apagar el Info HUD, abrir otra lista o cambiar la opción aparece el panel propio, sin parpadeo; `recogido` al completar un material; N quita los estados; sin Litematica el juego arranca. Medir `perf litematica hud` (tope 20 us).

---

### Task 5: Ventana con pestañas Zonas y Opciones

**Files:**
- Create: `J/client/screen/TabScreen.java`, `J/client/screen/OptionsScreen.java`
- Modify: `J/client/screen/ZonesScreen.java`, `J/client/AqHelperClient.java`, `J/common/model/Msg.java`, `es_es.json`

**Interfaces:**
- Consumes: `ClientOptions`, `PanelPosition.key()`, `LitematicaBridge.available()`, `ClientState.modeProblem()`.
- Produces:
  - `abstract class TabScreen extends Screen`, con `static final int TOP = 26` (primer píxel libre bajo las pestañas) y `shouldPause()` en `false`
  - `enum TabScreen.Tab { ZONES, OPTIONS }`, cada uno con su clave y su constructor `Function<Map<Tab, TabScreen>, TabScreen>`
  - `static void TabScreen.open(MinecraftClient, Tab)`: con `modeProblem()` escribe el texto en el chat y no abre; si no, `client.send(() -> client.setScreen(...))`
- Se rompe: `new ZonesScreen()` en `AqHelperClient`.

- [ ] **Step 1: Test que falla.** Añadir solo las constantes a `Msg` y ejecutar `./gradlew test --tests '*LangKeysTest'`. Expected: FAIL `no es_es text for aqhelper.tab.zones`.

| Constante | Clave | Texto |
|---|---|---|
| `TAB_ZONES` / `TAB_OPTIONS` | `aqhelper.tab.zones` / `aqhelper.tab.options` | Zonas / Opciones |
| `OPTION_LIST` | `aqhelper.option.list` | Lista |
| `LIST_IN_LITEMATICA` / `LIST_IN_PANEL` | `aqhelper.option.list.litematica` / `aqhelper.option.list.panel` | en el HUD de Litematica / panel aparte |
| `OPTION_POSITION` | `aqhelper.option.position` | Posición del panel |
| `KEY_TOGGLE` (cambia) | `aqhelper.key.toggle` | Mostrar u ocultar AQ-Helper (con Shift: abrir la ventana) |

- [ ] **Step 2: Implementar `TabScreen`.** `init()` pone un botón por pestaña, con el actual desactivado. Las pantallas se crean al entrar por primera vez y quedan en el mapa compartido, así que cada una conserva lo escrito al cambiar de pestaña.
- [ ] **Step 3: Adaptar `ZonesScreen`.** Extiende `TabScreen`, sin título; el contenido baja 9 px (campo en 26, `LIST_TOP` 84). Cada fila lleva `Items.CHEST` con `drawItem` y el nombre en verde (hall) o amarillo (bulk); el texto empieza en `x + 22`. Guardar, borrar, confirmación y narración no cambian; la confirmación vuelve a `this`.
- [ ] **Step 4: Implementar `OptionsScreen`** con dos `CyclingButtonWidget`, que llaman a `ClientOptions.set` al cambiar. Sin Litematica no se añade el de la lista.
- [ ] **Step 5: Comando y tecla.** `/aqhelper` abre `Tab.ZONES` hasta la Tarea 7 y `/aqhelper zonas` abre `Tab.ZONES`. En el tick, si la tecla se pulsó y `Screen.hasShiftDown()`, abre la ventana; si no, `toggleRendering`. Usa el mismo `KeyBinding`, así que vale con la tecla cambiada. Comentario: `shortcut: Shift se mira al final del tick; pasar a un mixin de teclado si alguien pierde pulsaciones`.
- [ ] **Step 6: Ejecutar** `./gradlew build`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 7: Commit** `feat: add a window with zones and options tabs`

**Mirar:** N y Shift+N, también con otra tecla asignada; guardar, borrar y cancelar una zona; el nombre a medio escribir sigue al ir a Opciones y volver, y al cambiar el tamaño; 320x240 sin solapes; las opciones siguen tras reiniciar el juego.

---

### Task 6: Búsqueda libre: estado y consumidores

**Files:**
- Create: `J/common/search/ActiveSearch.java`, `T/common/search/ActiveSearchTest.java`
- Modify: `J/client/ClientSearch.java`, `J/client/ClientState.java`, `J/client/AqHelperClient.java`, `J/client/litematica/{LitematicaBridge,LitematicaHud}.java`, `J/client/hud/MaterialHud.java`, `J/client/render/{BoxRenderer,SlotHighlighter}.java`, `J/common/search/{BoxViews,HudRows}.java`, `J/common/model/Msg.java`, `es_es.json`
- Test: `T/common/search/BoxViewsTest.java`, `T/common/search/HudRowsTest.java`

**Interfaces:**
- Produces:
  - `ActiveSearch`: `void setList(@Nullable SearchProgress)` (termina la libre), `void startFree(Collection<String>)`, `void endFree()`, `boolean isFree()`, `boolean exists()`, `boolean rendering()`, `void setRendering(boolean)`, `List<String> ids()`, `boolean wanted(String)`, `@Nullable SearchProgress list()`
  - `ClientSearch`: nuevos `startFree(Collection<String>)`, `endFree()`, `isFree()`, `hasSearch()`, `ids()`, `wanted(String)`; `progress()` sigue siendo la lista
  - `static Text ClientState.searchProblem()`: `modeProblem()`, o `NO_ZONES` sin zonas, o `null`
  - `BoxViews.of(List<String> ids, Predicate<String> wanted, ResultPacket)`
  - `static Panel HudRows.free(List<String> ids, @Nullable ResultPacket)`
- Se rompen: `BoxRenderer.rebuild` y las seis llamadas de `BoxViewsTest`, que pasan a un helper `views(result)` con `progress.ids()` e `id -> progress.remaining(id) > 0`. `WithdrawWatcher` no cambia.

- [ ] **Step 1: Tests que fallan**

```java
// ActiveSearchTest; casa = lista con 100 de STONE
@Test void theListComesBackAsItWas() {
    casa.setRendering(true); search.setList(casa);
    search.startFree(List.of(DIRT));
    assertTrue(search.rendering()); assertEquals(List.of(DIRT), search.ids());
    search.setRendering(false); assertFalse(search.rendering());
    search.endFree();
    assertTrue(search.rendering()); assertEquals(List.of(STONE), search.ids());
}
@Test void aListThatWasOffComesBackOff() { search.setList(casa); search.startFree(List.of(DIRT)); search.endFree(); assertFalse(search.rendering()); }
@Test void takingIsDiscountedFromThePausedList() {
    search.setList(casa); search.startFree(List.of(STONE));
    search.list().recordContainer(Map.of(), Map.of(STONE, 100L));
    assertTrue(search.wanted(STONE));
    search.endFree();
    assertFalse(search.wanted(STONE));
}
@Test void aNewListEndsTheFreeSearch()  { search.startFree(List.of(DIRT)); search.setList(casa); assertFalse(search.isFree()); }
@Test void repeatedIdsAreAskedOnce()    { search.startFree(List.of(DIRT, DIRT)); assertEquals(List.of(DIRT), search.ids()); }
@Test void withoutASearchNothingIsOn()  { search.setRendering(true); assertFalse(search.exists()); assertFalse(search.rendering()); }

// HudRowsTest.freeSearchShowsWhatThereIs: halls "hdd1" y "hdd11"
// STONE 20 y 80 sueltos; DIRT solo bulk 5184; SAND nada; pedidos en el orden SAND, DIRT, STONE
assertEquals(List.of(
        new Row(STONE, 100, new Status(Group.HALL, GREEN, Msg.HUD_PLACE_MORE, List.of("hdd11", 1))),
        new Row(DIRT, 0, new Status(Group.RESTOCK, YELLOW, Msg.HUD_BULK, List.of(5184L))),
        new Row(SAND, 0, new Status(Group.NONE, RED, Msg.HUD_NONE, List.of()))), panel.rows());
assertEquals(0, panel.none());
// con result null, todas las filas son HUD_READING
```

- [ ] **Step 2: Ejecutar** `./gradlew test`. Expected: FAIL de compilación, falta `ActiveSearch`.
- [ ] **Step 3: Implementar `ActiveSearch`** con un `LinkedHashSet` para la libre: conserva el orden y quita repetidos, que el servidor rechaza.
- [ ] **Step 4: Implementar `HudRows.free`** con `MaterialStatus.of(1, hall, bulk, ...)` y `HallPlace.of(halls, Long.MAX_VALUE)`. `hiddenRestock` y `none` son 0. Textos: `HUD_BULK` `bulk %s`, `HUD_FREE` `Búsqueda`.
- [ ] **Step 5: Adaptar `ClientSearch`.**
  - `progress` pasa a `ActiveSearch`; `sendStart` y `received` usan `ids()`. La respuesta de la otra búsqueda se descarta por su `searchId`, como hasta ahora.
  - `startFree`: `result = null`, envía el inicio, sube la versión. No llama a `forgetPlaced`: la lista sigue contando.
  - `endFree`: `result = null`; envía el inicio si la lista estaba encendida, y si no `SEARCH_STOP`.
  - `reset()` y `connected()` usan `setList`, que quita la libre.
- [ ] **Step 6: Adaptar los consumidores** según la tabla de Decisiones. `MaterialHud` deja en blanco una cantidad 0 y titula con `HUD_FREE`. `LitematicaHud` no añade nada con `isFree()`. `toggleRendering` usa `hasSearch()`. `LitematicaBridge.startSearch` usa `searchProblem()`.
- [ ] **Step 7: Ejecutar** `./gradlew test`. Expected: PASS.
- [ ] **Step 8: Commit** `feat: search items without a material list`

**Mirar, llamando a `ClientSearch.startFree` desde el driver:** panel `Búsqueda` con la lista en pausa; cajas, etiquetas y slots; sacar un material de la lista y verlo descontado al volver; volver con la lista encendida y apagada; N; cambio de dimensión; reconectar vuelve a la lista.

---

### Task 7: Pestaña Buscar

**Files:**
- Create: `J/common/search/ItemPicker.java`, `J/client/screen/SearchScreen.java`, `T/common/search/ItemPickerTest.java`
- Modify: `J/client/screen/TabScreen.java`, `J/client/AqHelperClient.java`, `J/common/model/Msg.java`, `es_es.json`

**Interfaces:**
- Consumes: `ClientSearch.{startFree, endFree, isFree, ids, isAir}`, `ClientState.searchProblem()`, `SearchPacket.MAX_IDS`, `TabScreen`.
- Produces: `ItemPicker(List<Entry> all, Collection<String> chosen)` con `record Entry(String id, String name)`, `void filter(String query)`, `List<String> visible()`, `void toggle(String id)`, `Set<String> chosen()`, `List<String> toSearch()`; `Tab.SEARCH`, la primera del enum.

- [ ] **Step 1: Tests que fallan**

```java
// entradas: oak_fence "Valla de roble", white_concrete "Hormigón blanco", sugar_cane "Caña de azúcar"
assertVisible("fence", "minecraft:oak_fence");
assertVisible("hormigon", "minecraft:white_concrete");
assertVisible("HORMIGÓN", "minecraft:white_concrete");
assertVisible("cana", "minecraft:sugar_cane");
assertVisible("white concrete", "minecraft:white_concrete");   // '_' cuenta como espacio
assertEquals(3, visible("").size());

@Test void enterWithoutChosenTakesTheFirst() { picker.filter("fence"); assertEquals(List.of("minecraft:oak_fence"), picker.toSearch()); }
@Test void chosenItemsSurviveTheFilter()     { picker.toggle("minecraft:sugar_cane"); picker.filter("fence"); assertEquals(List.of("minecraft:sugar_cane"), picker.toSearch()); }
@Test void nothingToSearchIsEmpty()          { picker.filter("zzz"); assertTrue(picker.toSearch().isEmpty()); }
@Test void noMoreThan512()                   { all600.forEach(big::toggle); assertEquals(512, big.chosen().size()); }
```

- [ ] **Step 2: Ejecutar** `./gradlew test`. Expected: FAIL de compilación, falta `ItemPicker`.
- [ ] **Step 3: Implementar `ItemPicker`.** Normaliza una vez por entrada: NFD sin marcas `\p{M}`, minúsculas con `Locale.ROOT` y `_` como espacio.
- [ ] **Step 4: Implementar `SearchScreen`.**
  - Items: `Registries.ITEM` sin los que cumplan `ClientSearch.isAir`. Elegidos al abrir: los de la búsqueda libre actual.
  - Medidas: panel `min(width - 12, 400)`; campo en `TOP`, 16 px de alto; cuadrícula desde 46 hasta `height - 38`, celdas de 18, 10 filas como máximo; línea en `height - 36`; botones en `height - 24`. En 320x240 son 16 por 8.
  - La rueda mueve una fila; cambiar el texto vuelve arriba; una barra de 2 px indica la posición.
  - Los elegidos llevan fondo verde. La línea muestra el nombre del item bajo el ratón y `Elegidos: 2`; si `searchProblem()` no es nulo, ese texto en rojo.
  - Un clic en la cuadrícula no quita el foco del texto. Enter con el foco en el texto hace lo mismo que el botón.
  - Buscar: no hace nada con `searchProblem()` o `toSearch()` vacío; si no, `startFree` y cierra. **Quitar búsqueda**: activo solo con `isFree()`; `endFree` y cierra.
- [ ] **Step 5: Textos y entrada.** `/aqhelper` y Shift+N abren `Tab.SEARCH`.

| Constante | Clave | Texto |
|---|---|---|
| `TAB_SEARCH` | `aqhelper.tab.search` | Buscar |
| `CLEAR_SEARCH` | `aqhelper.gui.clear_search` | Quitar búsqueda |
| `CHOSEN` | `aqhelper.gui.chosen` | Elegidos: %s |
| `ITEM_FILTER` | `aqhelper.gui.item_filter` | Nombre o id del item |
| `NO_SEARCH` (cambia) | `aqhelper.msg.no_search` | No hay ninguna búsqueda. Pulsa "Buscar en storage" en la material list de Litematica o escribe /aqhelper. |

- [ ] **Step 6: Ejecutar** `./gradlew build`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 7: Commit** `feat: add the item search tab`

**Mirar:** "fence" y "hormigon" con el juego en español; Enter con y sin elegidos; 320x240, escala 4 y 1920x1080; cambiar el tamaño con texto, elegidos y desplazamiento; Quitar búsqueda; el botón de Litematica termina la libre; borrar todas las zonas con la ventana abierta; desconectarse con ella abierta.

---

### Task 8: Entrega 1.1.0

**Files:**
- Modify: `gradle.properties`, `README.md`

**Interfaces:**
- Consumes: todo lo anterior, y las cifras y capturas del coordinador.

- [ ] **Step 1:** `mod_version=1.1.0+mc1.20.1`.
- [ ] **Step 2: README, en español:**
  - Requisitos: servidor y clientes necesitan la 1.1. Los estados dentro del HUD de Litematica piden Fabric Loader 0.15 o más nuevo en el cliente; con uno anterior sale el panel propio.
  - Registrar zonas: la concretera se registra como un hall con ese nombre.
  - Buscar: la búsqueda libre, la lista en pausa, `/aqhelper` y Shift+N (agachado también abre la ventana).
  - Qué dice la lista: la tabla de estados de la spec, los dos HUD, y que los avisos de chunks sin leer y de los 2000 contenedores solo salen en el panel propio.
  - Archivos: `config/aqhelper/options.json`.
  - Mediciones del cliente: las cifras nuevas, aunque pasen del tope.
  - Probado y sin probar: solo lo que se haya comprobado de verdad. Un loader anterior al 0.19.3 sigue sin probar.
- [ ] **Step 3: Ejecutar** `./gradlew build` y después `./gradlew runGametest`. Expected: los dos en verde y `build/libs/aqhelper-1.1.0+mc1.20.1.jar`.
- [ ] **Step 4:** Repetir con ese jar las dos comprobaciones del Step 7 de la Tarea 4. `git grep -nE '/home/|/mnt/'` no debe dar nada nuevo.
- [ ] **Step 5: Commit** `docs: describe 1.1 and set the version`

**Mirar:** la medición completa (500 cajas, 12 etiquetas, 15 iconos; HUD de Litematica; render apagado) y las capturas nuevas de `docs/img/`. Se enseñan al usuario antes de instalar o publicar.
