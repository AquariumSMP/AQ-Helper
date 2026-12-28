# AQ-Helper 1.4: storage temporal de una litematica

Fecha: 2026-12-27. Estado: aprobado por el usuario el 2026-12-27.

Amplía `2026-12-26-aq-helper-design.md`, `2026-12-27-ui-y-busqueda-design.md` y `2026-12-27-contar-storage-design.md`, que siguen valiendo en lo que aquí no cambia. Las decisiones marcadas **[usuario]** las tomó el usuario; las marcadas **[propuesta]** son del autor y se pueden corregir.

## Para qué

**[usuario]** Entre varios jugadores se juntan los materiales de una litematica en unos cofres provisionales. Lo que ya está ahí se descuenta de la material list de todos, para que nadie traiga dos veces lo mismo.

**[usuario]** La litematica se comparte con Syncmatica, así que todos la tienen cargada.

**[usuario]** Sirve para reunir. Al empezar a construir se borra el storage temporal.

Ningún mod de los instalados en el cliente lo hace. Syncmatica 0.3.11 tiene un botón de materiales sin terminar, que solo escribe un aviso en el log.

## Formas consideradas

1. Una lista compartida en el servidor, que todos ven sin cargar la litematica. Descartada: con Syncmatica ya la tienen todos, y habría que mantener la lista al día.
2. **[usuario] Elegida: descontar de la lista de cada uno**, atando el storage temporal al ID con que Syncmatica comparte la litematica. Ese ID es el mismo en todos los clientes, también en el de quien la comparte.
3. La 2 y además guardar en el servidor la última cuenta de lo que falta, para usarlo también mientras se construye. Descartada por ahora por el usuario. Se puede añadir después sin rehacer nada.

## Qué ve el jugador

Una pestaña **Obras**, entre Contar y Zonas:

```
[ Buscar ] [ Contar ] [ Obras ] [ Zonas ] [ Opciones ]

Litematica · Castillo
Selección · cajas: 1, chunks: 2
[        Crear storage temporal        ]

Castillo                                  [ Borrar ]
Ana · -120 64 880
Puente
Luis · the_nether 40 70 12
```

- La litematica es la que está elegida en Litematica. Los cofres se marcan con la selección, como en Contar y Zonas.
- Si falta algo, el botón queda apagado y la línea dice qué: Litematica, una selección, una litematica elegida, o que esté compartida con Syncmatica.
- La lista enseña todos los storages temporales del servidor, con quién los creó y dónde están. "Borrar" solo sale en los propios, y en todos para un op.

El descuento aparece al pulsar **Buscar en storage** en la material list, como el resto del mod:

- En la material list y en el HUD de Litematica, lo que hay en la obra cuenta como disponible, sumado a lo que lleva el jugador. El número que falta baja solo.
- En el panel del mod baja la cantidad de cada fila, y una línea dice cuánto se está descontando: `En la obra: 10 944 items`. En el título del HUD de Litematica se añade `· obra`.
- Un material que la obra ya cubre pasa a `en la obra`, en gris. En el panel su fila desaparece, igual que con `recogido`.
- Si alguien crea o borra el storage temporal con la búsqueda en marcha, el descuento aparece o se va sin volver a buscar.

## Reglas

**Crear**
- **[propuesta]** Lo crea cualquier jugador, sin ser op, si está en la misma dimensión y a 128 bloques o menos de todos los chunks de la selección, sin contar la altura. Lo comprueba el servidor.
- **[propuesta]** Uno por litematica. Para cambiar de cofres se borra y se crea otra vez.
- **[propuesta]** Topes: 256 cajas y 64 chunks por storage temporal, y 32 en todo el servidor.
- **[propuesta]** No puede cruzarse con un hall, un bulk ni otro storage temporal.
- Se llama como la litematica, sin `.litematic` y recortado a 32 letras. Syncmatica pone el nombre del archivo a la colocación de quien la descarga.

**Borrar**
- **[propuesta]** Lo borra quien lo creó o un op. Solo se quita la marca: los cofres no se tocan.

**Contar**
- Cuentan los mismos contenedores que en un bulk: cofres, cofres trampa, barriles, shulkers colocados y hoppers, con lo que haya dentro de los shulkers.
- Su contenido no suma en halls ni en bulks. El mod no manda a nadie a sacar de la obra: sin cajas en el mundo y sin ítems resaltados al abrir sus cofres.
- Lo que falta es `lista - lo que lleva el jugador - lo sacado de halls y bulks - lo que hay en la obra`, sin bajar de cero.
- Dejar en la obra algo sacado del hall no puede descontar dos veces: al cerrar un cofre de la obra, lo que el jugador dejó deja de contar como suyo. Así pasa ya hoy al devolver algo a un hall. Colocar un shulker lleno dentro de la obra cuenta igual que dejarlo en un cofre.
- Lo que otro jugador lleva encima no cuenta hasta que lo deja en la obra.
- El recordatorio de preguntar en Discord cuenta lo de la obra, y espera a que se haya leído entera.

## En el servidor

- Los storages temporales se guardan en `aq-helper/sites.json`, aparte de `zones.json`: un servidor que vuelva a la 1.3 conserva sus zonas.
- Se leen con el mismo índice que las zonas, como un tercer tipo. Heredan el tope de 0,3 ms por tick, la lectura desde disco de los chunks no cargados y el aviso de cambios.
- Se leen todos mientras haya alguna búsqueda, sean de su litematica o no. Por eso los topes son bajos.
- Crear o borrar uno relee solo sus chunks. Hasta la 1.3, cualquier cambio de zonas hacía releer todo y olvidaba los "en camino". Era raro porque solo lo hacía un op, pero una obra la crea cualquiera. El cambio vale también para halls y bulks.
- Un jugador puede crear o borrar una vez por segundo. Si va más rápido, el servidor le dice que espere.
- Un hall o un bulk creado después encima de una obra no se rechaza: manda sobre ella, como hoy un hall sobre un bulk.
- La respuesta de cada búsqueda lleva lo que hay de sus materiales en la obra de su litematica.

## Versiones

El protocolo sigue en 3. Hay canales nuevos para crear, borrar y listar. El ID de la litematica y las cantidades de la obra van al final de los paquetes de búsqueda que ya existen, y son opcionales.

- Cliente 1.3 en servidor 1.4: todo como hoy, sin descuento.
- Cliente 1.4 en servidor 1.3: todo menos la pestaña Obras, que lo avisa.
- Sin Syncmatica en el cliente, lo demás funciona igual.

## Límites conocidos

- Al construir, lo que sale de la obra vuelve a salir como que falta. Por eso se borra antes de empezar.
- Quien crea uno sobre los cofres de otro puede ver después, desde lejos, cuánto hay de los materiales de esa litematica. Para crearlo tuvo que estar al lado, y su nombre sale en la lista.
- El servidor no comprueba que el ID exista en Syncmatica. Si alguien borra la litematica allí, su storage temporal queda en la lista hasta que lo borren a mano. Si la vuelve a compartir, cambia el ID y hay que crear otro.
- Con `autoCollectMaterialListItem` de TweakerMore encendido, abrir un cofre de la obra saca de él lo que aún falte. Hay que apagarlo al dejar materiales.
- Lo que ya estaba en los cofres al crear el storage temporal se descuenta dos veces a quien lo hubiera sacado con la búsqueda en marcha. Se arregla pulsando otra vez "Buscar en storage", y el mensaje al crearlo lo dice.
- Con multiplicador mayor que 1, el HUD de Litematica escribe el total sin descontar nada, ni siquiera el inventario. El panel del mod sí descuenta.
- Una búsqueda guardada con la 1.3 no sabe de qué litematica es: hay que pulsar otra vez "Buscar en storage".

## Fuera de alcance

- Usarlo mientras se construye (forma 3).
- Repartirse los materiales o apuntar quién trae cada cosa.
- Avisar cuando la obra esté completa.
- Listas que no vienen de una litematica colocada, como las de un área o las de un archivo suelto.

## Lo que decide quien lo construya

Los nombres de clases y paquetes, cómo se lee el ID de Syncmatica sin exigir ese mod, y las medidas de la pestaña en ventanas pequeñas.

## Pruebas

- Unidad: la cuenta de lo que falta con la obra, incluido sacar del hall y dejar en la obra sin descontar dos veces; el aviso de Discord; ida y vuelta de los paquetes, y leerlos sin la parte nueva; el archivo, y los topes y permisos al crear y borrar.
- En el juego: el contenido de la obra sale en la búsqueda de su litematica y no en la de otra, ni suma en halls o bulks; un cambio en un cofre llega a dos jugadores a la vez; un chunk sin cargar se cuenta desde disco; crear lejos, encima de una zona o por segunda vez se rechaza. También con Lithium y C2ME.
- Medición: la misma de siempre con 2000 cofres dobles, más una obra de 64 chunks. No puede salir peor que sin ella.
- Cliente real con Syncmatica: compartir una litematica, crear la obra y ver bajar el número en un segundo cliente. Clientes y servidores 1.3 y 1.4 mezclados. La pestaña en 1920x1080 y en una ventana pequeña.
