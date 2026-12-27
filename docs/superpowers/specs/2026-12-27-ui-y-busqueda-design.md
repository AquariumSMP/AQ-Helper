# AQ-Helper 1.1: UI compacta, HUD de Litematica y búsqueda libre

Fecha: 2026-12-27. Estado: aprobado por el usuario el 2026-12-27.

Amplía `2026-12-26-aq-helper-design.md`, que sigue valiendo en todo lo que aquí no cambia. Las decisiones marcadas **[usuario]** las tomó el usuario; las marcadas **[propuesta]** son del autor y se pueden corregir.

## Para qué

El usuario probó la 1.0 en una copia de su main storage y pidió cuatro cosas:

1. **[usuario]** Mejorar la UI.
2. **[usuario]** Integrar la lista en el HUD de la material list de Litematica, de forma opcional, o dejarla fuera de él.
3. **[usuario]** Un modo de búsqueda que no dependa de una material list.
4. **[usuario]** Que el storage de la concretera tenga su sitio, y que todo sea compacto.

Lo que mostraron sus capturas de la 1.0:

- 14 de 15 filas decían "no hay en hall ni bulk". Un material que sí estaba en el hall quedó escondido en "y 11 más".
- El panel tapa un tercio del ancho de la pantalla.
- Registró el hall como nueve zonas, así que una fila puede nombrar muchas.

## Fuera de alcance

- Cantidades en la búsqueda libre: se elige qué buscar, no cuánto.
- Distinguir encantamientos o pociones: se sigue buscando por id de item.
- Un tipo de zona nuevo, unir o renombrar zonas.
- Navegar todo el contenido del storage.

## La concretera y las zonas

**[propuesta]** No hay un tipo nuevo. Un hall es un sitio donde el jugador recoge por sí mismo; un bulk es un sitio al que se pide restock. La concretera es un hall que se llama "concretera".

Para que eso sea útil y compacto, la fila de un material nombra solo el sitio al que hay que ir:

- Con un solo hall registrado no se nombra: `1 cofre`, `6 cofres`.
- Con varios, se nombra el primer hall, en el orden de la lista de zonas, que alcanza él solo.
- Si ninguno alcanza solo, se nombra el que más tiene y cuántos más hacen falta: `hdd11 +2`.

Así el concreto que no alcanza en el hall principal dice `concretera`, y el que sí alcanza sigue diciendo el hall. Para esto el servidor manda cuánto hay en cada hall, no solo cuáles lo tienen. El protocolo pasa a la versión 2: servidor y clientes necesitan la 1.1, y el handshake ya avisa si no coinciden.

## Filas y estados

Los mismos textos y colores en los dos HUD:

| Estado | Texto | Color |
|---|---|---|
| El hall alcanza, con algo suelto | `6 cofres` o el sitio | verde |
| El hall alcanza, todo en shulkers | lo mismo | naranja |
| No alcanza en el hall y hay en el bulk | `RESTOCK 64` | amarillo |
| No alcanza y el bulk no tiene, pero hay algo en el hall | `solo 64` | rojo |
| No hay en ningún sitio | `no hay` | rojo |
| Falta leer | `leyendo` | gris |
| Quedan chunks que no se pueden leer | `sin leer` | gris |
| Ya se sacó todo lo que hacía falta | `recogido` (solo en el HUD de Litematica) | gris |

Verde y naranja son los de las cajas del mundo.

## Dentro del HUD de Litematica

```
Material List · leyendo 40 %
[▣] Cherry Leaves · 2 cofres          128 (2 x 64)
[▣] Spruce Log · RESTOCK 64           384 (6 x 64)
[▣] Pink Wool · no hay                242 (3 x 64 + 50)
```

- El estado se añade al nombre de cada fila. Litematica sigue dibujando la lista: esquina, escala, número de líneas, orden y cantidades son los suyos.
- El título añade ` · leyendo 40 %` mientras se lee y, después, ` · RESTOCK: 3` si algún material lo necesita.
- Solo cuando la lista del HUD es la que se buscó (mismo nombre). Con otra lista no se añade nada.
- Mientras Litematica dibuja la lista con los estados, el panel propio no sale. Si su Info HUD está apagado, o el mixin no se pudo aplicar, sale el panel propio: la información nunca desaparece por esta opción.
- En el HUD de Litematica no caben el número de chunks sin leer ni el aviso de los 2000 contenedores: esas filas dicen `sin leer`, y los dos avisos salen solo en el panel propio.
- El mixin no puede romper Litematica ni chocar con TweakerMore, MasaGadget o Litemoretica. Si no se aplica, el juego arranca igual.

Descartado: un segundo panel debajo del de Litematica (repite la lista) y sustituir su dibujo entero (hay que copiar su lógica de posición y escala).

## Panel propio

```
AQ-Helper · cerezo
[▣] Cherry Leaves     4573   solo 64
[▣] Mangrove Fence      19   1 cofre
[▣] Spruce Log         384   RESTOCK 64
No hay: 23 materiales
```

- Icono, nombre, cantidad que falta y estado. Filas de 16 px o menos.
- Orden: primero lo que se recoge en el hall (alcanza, o `solo 64`), luego RESTOCK aunque el hall tenga una parte, luego lo que falta leer; dentro de cada grupo, de más a menos. Lo que no hay en ningún sitio no lleva fila: se resume en `No hay: 23 materiales`.
- 15 filas como máximo. Si sobran, `y 11 más`; si entre las escondidas hay restock, `y 11 más · RESTOCK: 3`.
- La posición se elige: izquierda o derecha, y arriba, centro o abajo. Por defecto izquierda y centro, como hasta ahora.

## Ventana

`/aqhelper` o **Shift + la tecla del render** (Shift+N) abren una ventana con tres pestañas. `/aqhelper zonas` sigue abriendo la de zonas. La ventana va centrada, con fondo propio y 336 px de alto como máximo; la cuadrícula llena lo que quede. **[propuesta]** N es la única letra sin uso directo en la instancia del usuario, así que no se pide otra tecla.

### Buscar

```
[ Buscar ]  [ Zonas ]  [ Opciones ]
> fence_
▣ ▣ ▣ ▣ ▣ ▣ ▣ ▣ ▣ ▣ ▣ ▣
Mangrove Fence                  2 elegidos
[ Buscar en storage ]  [ Quitar búsqueda ]
```

- Cuadrícula de iconos como la del inventario creativo, con el nombre del que está bajo el ratón. Con el texto vacío salen todos los items, menos el aire.
- El texto busca en el nombre traducido y en el id, sin distinguir mayúsculas ni tildes: "fence" y "hormigon" funcionan con el juego en español.
- Un clic elige o quita un item. **Enter** busca los elegidos; si no hay ninguno, el primero de la cuadrícula.
- Se pueden elegir 512 items como máximo, el límite del servidor.

### Resultado de una búsqueda libre

- Cajas, etiquetas y slots resaltados como en la búsqueda normal.
- Siempre en el panel propio, con el título `Búsqueda`: cuánto hay en los halls y en qué sitio (`hdd11 +2`: el que más tiene y en cuántos más hay). Si solo hay en el bulk, `bulk 5184` en amarillo. Si no hay, `no hay`. Aquí las filas que no hay sí se muestran, porque se preguntó por ellas.
- No hay cantidad necesaria: nada se descuenta de esta búsqueda ni desaparece al recogerlo.

### La material list mientras tanto

- Una búsqueda libre deja la lista en pausa. Lo que se saca del storage se le sigue descontando.
- **Quitar búsqueda** vuelve a la lista como estaba, encendida o apagada.
- Pulsar "Buscar en storage" en una material list termina la búsqueda libre.
- La tecla del render apaga y enciende lo que esté activo.
- La búsqueda libre sobrevive a un cambio de dimensión, no a desconectarse.

### Zonas

La pantalla de la 1.0 dentro de la pestaña: icono de cofre y color por tipo (hall verde, bulk amarillo), y en cada fila nombre, tipo, dimensión y cajas. Guardar y borrar funcionan igual, con la confirmación.

### Opciones

- **Lista:** en el HUD de Litematica, o panel aparte. Por defecto en el de Litematica. Sin Litematica no se muestra esta opción.
- **Posición del panel:** las seis.

Se guardan en `config/aqhelper/options.json`. Un archivo ilegible se ignora con un aviso en el log y valen las de por defecto.

## Rendimiento

| Dónde | Tope |
|---|---|
| Cliente, 500 cajas, 12 etiquetas y panel propio con 15 iconos | 0,2 ms por frame de media |
| Cliente, lo añadido al HUD de Litematica | 0,02 ms por frame |
| Cliente, render apagado | sin trabajo por frame |
| Servidor | igual que antes: nada nuevo por tick |

Los iconos son lo más caro de dibujar, y la 1.0 ya gastaba 0,18 de los 0,2 ms: se guardan en la malla del panel como el texto. Las cifras medidas van al README aunque no gusten.

## Pruebas

- Unitarias: elección del sitio, estados, orden y resumen de las filas, filtro de texto, opciones, paquete de resultados con cantidades por hall.
- De juego: resultados con varios halls y cantidad en cada uno.
- En el cliente real, con capturas: los dos HUD, la caída al panel propio cuando el Info HUD está apagado, las tres pestañas, una búsqueda libre con una lista en pausa y su vuelta, y ventanas pequeñas (escala 4).
- Con el cliente real y las versiones de TweakerMore, MasaGadget y Litemoretica del usuario: arranca y el HUD integrado sale.
- Medición de los topes del cliente.

Se entrega como 1.1.0. Las capturas se enseñan al usuario antes de instalarlo o publicarlo.
