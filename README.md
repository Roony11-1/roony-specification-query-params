# roony-specification-query-params

Adaptador de parámetros de consulta HTTP para [`roony-specification-core`](https://github.com/Roony11-1/roony-specification-core).

`roony-specification-query-params` convierte parámetros de consulta representados como `Map<String, String>` en `FilterConditions`, permitiendo transformar directamente un query string HTTP en condiciones de filtrado reutilizables por los adaptadores de persistencia.

```text
HTTP Query Parameters
        │
        ▼
Map<String, String>
        │
        ▼
roony-specification-query-params
        │
        ▼
FilterConditions
        │
        ├───────────────┐
        ▼               ▼
      JPA             Spring
```

El módulo no depende de Spring, JPA ni Jakarta.

## ¿Qué problema resuelve?

Las aplicaciones HTTP suelen recibir filtros mediante query parameters:

```text
GET /productos?nombre=teclado&precio=gte:10000&estado=in:ACTIVO,INACTIVO
```

Estos valores llegan normalmente como pares clave-valor:

```java
Map<String, String> params;
```

Este módulo se encarga de interpretar esa representación y transformarla en el modelo definido por `roony-specification-core`.

```text
Map<String, String>
        │
        ▼
QueryParamsFilterParser
        │
        ▼
FilterConditions
```

La responsabilidad queda separada de los módulos de persistencia:

* Este módulo interpreta la entrada HTTP.
* `roony-specification-core` define la semántica de los filtros.
* `roony-specification-jpa` adapta los filtros a Jakarta Criteria API.
* `roony-specification-spring` los integra con Spring Data JPA.

## Características

* Conversión de `Map<String, String>` a `FilterConditions`.
* Sintaxis de operadores orientada a HTTP mediante `:`.
* Compatibilidad con la sintaxis nativa de `roony-specification-core`.
* Soporte para operadores de uno y múltiples valores.
* Soporte para aliases.
* Allowlist de campos filtrables **nativa** vía overloads aditivos con `entityType` (estrategia híbrida `@Filterable`/`FilterableModel`, **default-deny**, rechazo en `roony-specification-core`) **y** vía `IFilterParser` inyectable (wrapper manual, sigue soportado); ver [Restringir qué campos son filtrables](#restringir-qué-campos-son-filtrables).
* Exclusión automática de parámetros de paginación y ordenamiento.
* Validación explícita de operadores y valores.
* Sin dependencia de Spring.
* Sin dependencia de JPA.
* Sin dependencia de Jakarta.

## Instalación

### Maven

```xml
<dependency>
    <groupId>io.github.roony11-1</groupId>
    <artifactId>roony-specification-query-params</artifactId>
    <version>2.4.0</version>
</dependency>
```

Requiere Java 21. Esta versión requiere `roony-specification-core` 2.4.0; si no estás publicando, asegúrate de tener instalado el core 2.4.0 (`mvn clean install -Dgpg.skip=true` en `roony-specification-core`, o añádelo explícitamente con `<version>2.4.0</version>`).

> 2.4.0 todavía no está publicada en Maven Central (límite mensual de publicación).
> Mientras tanto puede instalarse localmente desde el repositorio:
>
> ```powershell
> git clone https://github.com/Roony11-1/roony-specification-query-params.git
> cd roony-specification-query-params
> mvn clean install -Dgpg.skip=true
> ```
>
> (requiere tener core 2.4.0 instalado primero)

## Uso

El punto de entrada principal es `QueryParamsFilterParser`.

```java
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.queryparams.QueryParamsFilterParser;

Map<String, String> params = Map.of(
        "sucursal", "like:Central",
        "precio", "gte:100",
        "estado", "in:ACTIVO,INACTIVO"
);

FilterConditions conditions =
        QueryParamsFilterParser.parse(params);
```

### Ejemplo con una lista

Supongamos un objeto de dominio con tres campos:

```java
public record Producto(String nombre, Integer precio, String estado) {}
```

```java
import java.util.List;
import java.util.Map;

import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.memory.InMemoryFilter;
import io.github.roony11_1.specification.queryparams.QueryParamsFilterParser;

List<Producto> productos = List.of(
        new Producto("Teclado", 120, "ACTIVO"),
        new Producto("Mouse", 80, "INACTIVO"),
        new Producto("Monitor", 300, "ACTIVO")
);

Map<String, String> params = Map.of(
        "nombre", "like:Teclado",
        "precio", "gte:100",
        "estado", "in:ACTIVO,INACTIVO"
);

FilterConditions conditions = QueryParamsFilterParser.parse(params);

// Tres FilterCondition: campo, operador y valor
List<FilterCondition> filtros = conditions.getConditions();

// Este módulo no ejecuta la consulta ni conoce la List<Producto>:
// solo interpreta los parámetros. Para obtener la lista filtrada sin
// persistencia, el core incluye un ejecutor de referencia en memoria:
List<Producto> filtrados = new InMemoryFilter().filter(productos, conditions);
// [Producto[nombre=Teclado, precio=120, estado=ACTIVO]]
```

`InMemoryFilter` viene de `roony-specification-core` 2.0.0 (`io.github.roony11_1.specification.core.memory.InMemoryFilter`); no añade dependencia nueva a este módulo. Condiciones combinadas con `AND`, resultado inmutable, los 12 operadores, conversión al tipo del campo y rutas anidadas `a.b`. Ver el README de `roony-specification-core`.

Y el resultado puede ser utilizado posteriormente por los adaptadores de persistencia:

```text
Map<String, String>
        │
        ▼
QueryParamsFilterParser
        │
        ▼
FilterConditions
        │
        ▼
roony-specification-jpa
        │
        ▼
Criteria Predicate
```

## Sintaxis

### Igualdad simple

Cuando no se especifica un operador, se utiliza `EQ`:

```text
?nombre=Juan
```

se interpreta como:

```text
nombre EQ Juan
```

### Operadores

Los operadores pueden expresarse mediante la sintaxis:

```text
operador:valor
```

Por ejemplo:

```text
?precio=gt:1000
?precio=gte:1000
?precio=lt:5000
?precio=lte:5000
?estado=neq:INACTIVO
?email=like:@gmail.com
?nombre=ilike:juan
```

El parser transforma esta representación a las condiciones definidas por `roony-specification-core`.

| Query parameter         | Condición                   |
| ----------------------- | --------------------------- |
| `precio=gt:1000`        | `precio GT 1000`            |
| `precio=gte:1000`       | `precio GTE 1000`           |
| `precio=lt:5000`        | `precio LT 5000`            |
| `precio=lte:5000`       | `precio LTE 5000`           |
| `estado=neq:INACTIVO`   | `estado NE INACTIVO`        |
| `email=like:@gmail.com` | `email LIKE '%@gmail.com%'` |
| `nombre=ilike:juan`     | `nombre ILIKE '%juan%'`     |
| `estado=is_null:true`   | `estado IS NULL`            |
| `estado=is_not_null:true` | `estado IS NOT NULL`      |

Para los operadores unarios el valor tras `:` se ignora; sirve solo para activar la sintaxis de operador (`is_null:true`). `estado=is_null` **sin** `:` se interpreta como `estado EQ 'is_null'`.

### Operadores unarios

`IS_NULL` / `IS_NOT_NULL` no llevan valor. En query-params se activan con `:` y cualquier contenido tras `:` se ignora:

```text
?estado=is_null:true
?estado=is_not_null:true
```

| Query parameter         | Condición          |
| ----------------------- | ------------------ |
| `estado=is_null:true`   | `estado IS NULL`   |
| `estado=is_not_null:true` | `estado IS NOT NULL` |

```text
?estado=is_null          → estado EQ 'is_null'   (sin ':' no es operador)
?estado=is_null:x        → estado IS NULL        (el valor tras ':' se ignora)
?estado=is_null:true:extra → estado IS NULL
```

También puede utilizarse la sintaxis nativa del core:

```text
?precio=gte|100
?estado=is_null|
?estado=is_not_null|
```

(en la forma nativa `|`, el `|` es obligatorio y no lleva nada detrás; `estado=is_null|` produce `estado IS NULL`).

## Operadores multi-valor

Los operadores que requieren múltiples valores pueden utilizarse directamente desde los query parameters.

### IN

```text
?estado=in:ACTIVO,INACTIVO
```

se transforma en:

```text
estado IN (ACTIVO, INACTIVO)
```

### BETWEEN

```text
?precio=between:100,1000
```

se transforma en:

```text
precio BETWEEN 100 AND 1000
```

Estos valores son delegados al parser de `roony-specification-core`.

## Combinación lógica: AND, OR, NOT

`QueryParamsFilterParser.parse(...)` produce `FilterConditions` = **AND** plano (sin cambios). Para **OR / NOT / agrupación**, el módulo añade **`QueryParamsExpressionParser`**, que produce un `FilterExpression` del core (**AND + OR + NOT**; con NOT se pueden construir **proposiciones**). **Solo en `roony-specification-query-params`; no se toca `roony-specification-jpa`.** **Sin XOR.** **Aditivo; sin breaking; sin nueva dependencia.**

### Sintaxis

```java
import io.github.roony11_1.specification.core.filter.FilterExpression;
import io.github.roony11_1.specification.queryparams.QueryParamsExpressionParser;

FilterExpression expr = QueryParamsExpressionParser.parse(
        "([nombre=like:Teclado] OR [precio=gte:300]) AND NOT [estado=INACTIVO]");

// ejecutar en memoria (core):
List<Producto> filtrados = new io.github.roony11_1.specification.core.memory.InMemoryFilter()
        .filter(productos, expr);
```

**Gramática** (keywords `AND`, `OR`, `NOT`, **case-insensitive**; espacios insignificantes fuera de `[...]`):

```text
expression := or
or         := and (OR and)*
and        := not (AND not)*
not        := NOT not | primary
primary    := '(' expression ')' | '[' field '=' value ']'
```

* Cada condición va entre corchetes **`[field=value]`** para que su valor **no colisione** con `AND`/`OR`/`NOT`, paréntesis ni separadores. Los ejemplos `?campo=...` de arriba se ponen dentro de `[...]`; la sintaxis por campo es la **misma** (`field=value`, `field=op|value...`, `field=op:value...`, `in:a,b`, `between:a,b`, `is_null|`, escape `\|`/`\\`, `operador:valor` ↔ `operador|`, `in:`/`between:`).
* Dentro de `[...]`, el **`=` primero** separa campo y valor; un `]` literal en el valor se escribe **`\]`**; espacios insignificantes fuera de `[...]`; campo se hace `trim`.
* **Precedencia:** `NOT` > `AND` > `OR`. `a OR b AND c == a OR (b AND c)`. Paréntesis `(...)` para agrupar. `NOT NOT a == a`.
* Se requiere **keyword explícito** `AND`/`OR`; la lista plana sin keywords es `QueryParamsFilterParser.parse(Map)`. Cadena vacía/nula ⇒ `FilterExpression.and()` (**verdadero**).
* **Semántica** (SQL 3VL, `AND[]=TRUE`, `OR[]=FALSE`, NULL/`UNKNOWN`, etc.): ver `FilterExpression` en el README de `roony-specification-core`. Una condición sobre campo `null` es `UNKNOWN` salvo `IS_NULL`; `NOT UNKNOWN = UNKNOWN`; solo `TRUE` conserva la fila, igual que en SQL y que en `InMemoryFilter`.
* **Sin XOR.** `a XOR b = (a AND NOT b) OR (NOT a AND b)`.

### Aliases y allowlist

Mismas reglas que `QueryParamsFilterParser`:

* `aliases` (key→key') **query-params** se aplican antes; luego `FilterableFilterParser` resuelve alias del modelo; **un alias no abre un campo no declarado**; rechazo en core.
* Overloads con `entityType` (`@Filterable` + `FilterableModel`, **default-deny**) construyen `FilterableFilterParser`; la combinación lógica **no amplía**; cada hoja se valida (`INVALID_FIELD`/`INVALID_OPERATOR`); `baseParser` solo es base de sintaxis/valores. No se enumera la allowlist. **No es control de acceso BD.**
* **`page`/`size`/`sort`** reservados: una condición `[page=...]`/`[size=...]`/`[sort=...]` se **rechaza** (`INVALID_FIELD`), **no se omite** (omitir una hoja dentro de `OR`/`NOT` cambiaría la proposición). Un alias no los reabre.
* Condición malformada (`[a=1] AND`, `(`, `[`, `[a=1]`, `[a=]`, `[a]`, `[=x]`, `[a=1] x`…) ⇒ `FilterException` `INVALID_OPERATOR`. Operador por campo inválido ⇒ `INVALID_OPERATOR`. Campo no filtrable ⇒ `INVALID_FIELD`. **No se enumera la allowlist.**

### API añadida

```java
// sin allowlist:
static FilterExpression parse(String filter);
static FilterExpression parse(String filter, Map<String, String> aliases);
static FilterExpression parse(String filter, Map<String, String> aliases, IFilterParser parser);

// con allowlist nativa (entityType; default-deny; base custom opcional):
static FilterExpression parse(String filter, Class<?> entityType);
static FilterExpression parse(String filter, Class<?> entityType, Map<String, String> aliases);
static FilterExpression parse(String filter, Class<?> entityType, Map<String, String> aliases, IFilterParser baseParser);
```

### XOR

No hay `XOR` en `FilterOperator`, `FilterExpression` ni en esta sintaxis. Se arma con AND + OR + NOT (y con `(...)`, `in:`, `neq`, `is_null`, …):

```text
(a AND NOT b) OR (NOT a AND b)
```

## Parámetros ignorados

Los parámetros relacionados con paginación y ordenamiento se excluyen automáticamente de las condiciones de filtrado:

```text
page
size
sort
```

Por ejemplo:

```text
?page=0&size=20&sort=nombre&estado=ACTIVO
```

produce únicamente la condición:

```text
estado EQ ACTIVO
```

Esto permite utilizar el parser junto con APIs que reciben simultáneamente filtros y parámetros de paginación.

## Aliases

Los aliases permiten exponer nombres diferentes en la API respecto de los nombres utilizados internamente.

Por ejemplo:

```java
Map<String, String> aliases = Map.of(
        "cat", "categoria",
        "edad", "cliente.edad"
);

FilterConditions conditions =
        QueryParamsFilterParser.parse(params, aliases);
```

De esta forma:

```text
?cat=ELECTRONICA
?edad=gte:18
```

puede representar:

```text
categoria EQ ELECTRONICA
cliente.edad GTE 18
```

Los aliases permiten desacoplar el contrato público de la API de la estructura interna utilizada por la aplicación.

## API

El módulo expone estos métodos:

```java
// firmas actuales (sin allowlist nativa; permiten todo salvo page/size/sort):
static FilterConditions parse(
        Map<String, String> params
);

static FilterConditions parse(
        Map<String, String> params,
        Map<String, String> aliases
);

static FilterConditions parse(
        Map<String, String> params,
        Map<String, String> aliases,
        IFilterParser parser
);

// overloads aditivos con allowlist nativa (entityType; default-deny; ver §Restringir qué campos son filtrables):
static FilterConditions parse(
        Map<String, String> params,
        Class<?> entityType
);

static FilterConditions parse(
        Map<String, String> params,
        Class<?> entityType,
        Map<String, String> aliases
);

static FilterConditions parse(
        Map<String, String> params,
        Class<?> entityType,
        Map<String, String> aliases,
        IFilterParser baseParser
);
```

En las tres firmas actuales, el segundo método permite proporcionar un conjunto de aliases para transformar los nombres recibidos desde la API.

El tercero además permite inyectar un parser propio (`io.github.roony11_1.specification.core.parser.IFilterParser`); `null` se rechaza. El parser por defecto es `DefaultFilterParser.withDefaults()`, que es extensible con sintaxis propias:

```java
IFilterParser parser = DefaultFilterParser.withDefaults();

FilterConditions conditions =
        QueryParamsFilterParser.parse(params, aliases, parser);
```

### Restringir qué campos son filtrables

**Sin `entityType` (firmas actuales, sin cambios):** por defecto, **toda clave del `Map` que no sea `page`/`size`/`sort`** (y cualquier `alias`, renombrado a su campo interno) genera una condición; **no se aplica allowlist nativa**. Un campo existente en la entidad pero no querido sí se filtra; un campo inexistente no se ignora, falla más adelante (`FilterException INVALID_FIELD` en el adaptador o `InMemoryFilter`). El **modo leniente** (ignorar en silencio) **solo** existe envolviendo manualmente el parser (`IFilterParser` inyectable), ver más abajo. Las firmas `parse(params[, aliases[, IFilterParser]])` siguen intactas y **siguen permitiendo todo**.

**Con `entityType` (overloads aditivos; sin breaking):** allowlist **nativa** en `roony-specification-core`, **estrategia híbrida**, **default-deny**:

```java
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.queryparams.QueryParamsFilterParser;

// @Filterable en Producto y/o Producto implementa FilterableModel (núcleo de roony-specification-core):
FilterConditions conditions = QueryParamsFilterParser.parse(params, Producto.class);

FilterConditions c2 = QueryParamsFilterParser.parse(params, Producto.class, aliases);

FilterConditions c3 = QueryParamsFilterParser.parse(params, Producto.class, aliases, baseParser);
```

* **Fuente:** `io.github.roony11_1.specification.core.filter` — `@Filterable` (`FIELD`/`METHOD`/`RECORD_COMPONENT`; `operators` vacío = todos; `externalName`; `nested`; records; herencia; `transient`/`static`/sintéticos no; no se requiere `public`; falla cerrado) como **fuente primaria** + `FilterableModel` **opcional** (entidad lo implementa o se pasa explícitamente; **modelo presente ⇒ manda**; `@Filterable` no amplía; `FilterableModel.none()` ⇒ nada; `filterableFields()` vacío ⇒ nada; `FilterableModel.of(...)`). **Política:** `FilterableFields.of(entityType)` respeta `@FilterMode` del modelo (`STRICT` por defecto = default-deny; `OPEN` = todos los campos legibles salvo `@NotFilterable`). **`@NotFilterable` gana siempre** (también sobre `@Filterable`). Sin `@Filterable` y sin `FilterableModel` en `STRICT`, **nada es filtrable**; campo no declarado / nombre mal escrito ⇒ rechazo.
* Construye un `FilterableFilterParser` (`io.github.roony11_1.specification.core.filter`) por entidad; **rechazo en `roony-specification-core`**, no aquí.
* Campo **no filtrable** (o `page`/`size`/`sort`, no resoluble, conflicto…) → `FilterException(FilterErrorCode.INVALID_FIELD)`; **operador conocido-pero-no-permitido** (`@Filterable(operators=…)` / `allowedOperators`, vacío = todos; check sobre `FilterCondition.getOperator()` normalizado, `neq`/`equals`, case-insensitive; aridad `INVALID_ARITY`/`MISSING_VALUE`; `INVALID_COLLECTION` aguas abajo (conversión `IN`); valor no válido `INVALID_VALUE`; aplicabilidad al tipo aguas abajo `UNSUPPORTED_TYPE`…) → `FilterException(FilterErrorCode.INVALID_OPERATOR)`. Mapear a HTTP 400; **no enumerar al cliente** la allowlist; `FilterErrorCode` reutilizado; sin nueva enumeración de error. Con `entityType`, la allowlist nunca es leniente: un campo no filtrable = **rechazo**; el modo leniente (`Optional.empty()` ignorar) **solo** existe en el wrapper manual actual. Para `OPEN` puntual sin anotar el modelo, construye `new FilterableFilterParser(FilterableFields.of(entityType).withPolicy(FilterPolicy.OPEN))` y pásalo como parser.
* `entityType == null` → `NullPointerException`; `baseParser == null` → `NullPointerException`; `params` nulo → sin condiciones; `aliases` nulo → alias vacío.
* **`baseParser`** = parser base para **sintaxis/valores** (`operador:valor` ↔ `operador|`, `in:`, `between:`, escape, sintaxis propia; default `DefaultFilterParser.withDefaults()`); **la allowlist se aplica encima** en `FilterableFilterParser`. No sustituye la allowlist.
* **Orden fijo / `field` post-alias:** `page`/`size`/`sort` excluidos **sobre la clave original** (antes de alias); query-params `aliases` (key→key'); luego `FilterableFields` alias→interno (`@Filterable(externalName)` + `FilterableModel.aliases()` + `aliases`, **encadenados**; query-params primero; luego `FilterableFields`; **evitar duplicar**; conflicto ⇒ falla cerrado); **chequeo siempre sobre nombre interno tras alias**; **un alias no abre un campo no declarado**; `page/size/sort` incluido vía alias **no reabre**; el campo emitido en `FilterCondition` es el **nombre interno**; raw `null`/`""` → **sin condición**; **`Optional.empty()` no salta el check de campo** (default-deny); `page`/`size`/`sort` no generan condición; `toCoreSyntax`, `EXCLUDED_PARAMS`, `in:`/`between:`, `IN_PREFIX`/`BETWEEN_PREFIX` sin cambios.
* **Nested `a.b`:** `@Filterable(nested=true)` en `a` + `@Filterable` en `b` en el tipo anidado, o camino explícito `a.b`; operadores del campo hoja; raíz `a` no implica `a.b`; tipo no resoluble ⇒ falla cerrado; ciclos; `InMemoryFilter` lee `a.b`; JPA `a.b` implica join aguas abajo.
* **Coexistencia con wrapper manual `IFilterParser`:** sigue soportado (ver más abajo). Con `entityType`, `baseParser` es solo la base; la allowlist la aplica `FilterableFilterParser` encima. Un wrapper manual restringido + `parse(params, aliases, restricted)` (firmas actuales) sigue funcionando sin `entityType`.

**Wrapper manual `IFilterParser` (sigue soportado; independiente de las firmas con `entityType`):** como `IFilterParser` es extensible, se **envuelve** el parser por defecto para aceptar solo un conjunto de campos, sin tocar la librería:

```java
import java.util.Optional;
import java.util.Set;

import io.github.roony11_1.specification.core.exceptions.FilterErrorCode;
import io.github.roony11_1.specification.core.exceptions.FilterException;
import io.github.roony11_1.specification.core.parser.DefaultFilterParser;
import io.github.roony11_1.specification.core.parser.IFilterParser;

Set<String> filterable = Set.of("nombre", "precio");   // tantos como quieras

IFilterParser base = DefaultFilterParser.withDefaults();

IFilterParser restricted = (field, rawValue) -> {
    if (!filterable.contains(field))
        throw new FilterException(
                FilterErrorCode.INVALID_FIELD, field,
                "Campo no filtrable: " + field);   // estricto…
        // return Optional.empty();                 // …o leniente: ignorar
    return base.parse(field, rawValue);
};

FilterConditions conditions =
        QueryParamsFilterParser.parse(params, aliases, restricted);
```

Detalles del wrapper manual:

* `field` llega **ya resuelto por alias**: lista los **nombres internos** (`nombre`, `precio`, `direccion.ciudad`…), no los alias externos. Un alias no puede saltarse la restricción; el ejemplo `"cat" -> "categoria"` exige `filterable` con `categoria`. En las firmas con `entityType`, los alias propios del modelo (`@Filterable(externalName)` + `FilterableModel.aliases()`) también se resuelven antes del check.
* `page`, `size`, `sort` ya se excluyen antes; no hace falta incluirlos ni restringirlos. Con `entityType`, `page/size/sort` siguen excluidos.
* Campo **no filtrable** → **estricto**: `FilterException(FilterErrorCode.INVALID_FIELD)` (mapear a HTTP 400); **leniente**: `Optional.empty()` para omitirlo en silencio. **La leniencia solo aplica aquí (wrapper manual); con `entityType`, campo no filtrable = rechazo.** Las firmas con `entityType` no tienen modo leniente.
* Campo permitido pero **inexistente** en la entidad → sigue fallando después en el adaptador de persistencia / `InMemoryFilter`, no aquí. (Con `entityType`, `FilterableFields` ya solo abre campos legibles/resolubles; `InMemoryFilter` vuelve a rechazar campo inexistente `INVALID_FIELD`.)
* **Rutas anidadas** `a.b`: decidir si se permite solo el campo completo `a.b` o también la raíz `a`. `field` llega íntegro (`direccion.ciudad`); en el wrapper manual tú decides; con `entityType`, se aplican las reglas nested de `FilterableFields`.
* La protección aplica a la **entrada** (qué condiciones se generan). Si un campo permitido expone un operador sensible (`LIKE`, rango…), restringir `FilterOperator` dentro del wrapper (o con `@Filterable(operators=…)`/`allowedOperators` en `entityType`) o aplicar política en la capa de persistencia; **no es control de acceso por sí sola**.

**Seguridad:** la allowlist es de **entrada**; **no es control de acceso BD**; la capa de persistencia **no debe confiar solo** en esto; construir `Criteria`/`Specification`, **nunca concatenar SQL**; no loguear valores sensibles; `page`/`size`/`sort` fuera; no enumerar al cliente la allowlist; restringir operadores sensibles y aplicar política aguas abajo. **Hibernate `@Filter`** distinto (inyecta `WHERE`; no es seguridad). **`IFilterSyntax` no sirve para restringir**: `supports(String rawValue)` no recibe el campo; `EqualitySyntax.supports` siempre `true`; la restricción va en `IFilterParser.parse` (no se usa `IFilterSyntax` para la allowlist); `FilterableFilterParser` no reemplaza `DefaultFilterParser` por defecto. **Aditivo, sin breaking**; `InMemoryFilter` ya rechaza campo inexistente; la allowlist aplica en construcción (`FilterableFilterParser`/`FilterableFields.validate`). Ver README de `roony-specification-core`.

## Errores

Los errores de sintaxis o de valores inválidos generan `FilterException`, definida en `roony-specification-core`.

Por ejemplo:

```text
?precio=foo:100
```

cuando `foo` no corresponde a un operador válido.

También se rechazan expresiones incompletas o malformadas:

```text
?precio=gt:
?estado=in:
?precio=between:100
```

Los operadores desconocidos no se ignoran ni se corrigen automáticamente: el parser falla explícitamente.

Esto permite detectar errores en los filtros en lugar de generar consultas ambiguas.

## Arquitectura

El módulo ocupa la capa de entrada de la familia `roony-specification`:

```text
HTTP
 │
 │ Query Parameters
 ▼
roony-specification-query-params
 │
 │ Map<String, String>
 ▼
roony-specification-core
 │
 │ FilterConditions
 ├───────────────────────┐
 ▼                       ▼
roony-specification-jpa  Otros adaptadores
 │
 ▼
Jakarta Criteria API
 │
 ▼
JPA / Hibernate
```

En una aplicación Spring Data JPA:

```text
HTTP Query Parameters
        │
        ▼
query-params
        │
        ▼
specification-core
        │
        ▼
specification-jpa
        │
        ▼
specification-spring
        │
        ▼
Spring Data JPA
```

Cada módulo mantiene una responsabilidad independiente:

| Módulo                             | Responsabilidad                             |
| ---------------------------------- | ------------------------------------------- |
| `roony-specification-core`         | Modelo y semántica de filtros               |
| `roony-specification-query-params` | Query parameters → `FilterConditions`       |
| `roony-specification-jpa`          | `FilterConditions` → Criteria `Predicate`   |
| `roony-specification-spring`       | Integración con Spring Data `Specification` |

Una característica importante de esta separación es que `roony-specification-spring` **no necesita conocer los query parameters HTTP**. Recibe únicamente las condiciones ya interpretadas por las capas anteriores.

## Dependencias

La única dependencia directa es:

```text
roony-specification-core
```

El módulo no requiere:

* Spring
* Spring Data
* Hibernate
* Jakarta Persistence
* Servidor HTTP

Esto permite utilizar el parser en cualquier aplicación Java que trabaje con el modelo de `roony-specification-core`.

## Proyecto relacionado

* [`roony-specification-core`](https://github.com/Roony11-1/roony-specification-core) — Modelo y semántica de las condiciones de filtrado.
* [`roony-specification-jpa`](https://github.com/Roony11-1/roony-specification-jpa) — Adaptación de las condiciones a Jakarta Criteria API.
* [`roony-specification-spring`](https://github.com/Roony11-1/roony-specification-spring) — Integración con Spring Data JPA.

## Versionado

El proyecto utiliza versionado semántico mediante versiones publicadas en Maven Central.

La versión actual es:

```text
2.4.0
```

### Novedades 2.4.0

* Depende de `roony-specification-core` **2.4.0**: `FilterPolicy` (`STRICT`/`OPEN`), `@FilterMode`, `@NotFilterable`, constructor con la clase de entidad en los builders y `policy(...)`.
* El parser de query params (`QueryParamsFilterParser`, `QueryParamsExpressionParser`) no cambia su API: las firmas con `entityType` delegan en `FilterableFields.of(entityType)`, que ahora respeta `@FilterMode` y `@NotFilterable`. Las firmas sin `entityType` siguen sin allowlist.

## Versionado anterior

### Novedades 2.3.0

* Depende de `roony-specification-core` **2.3.0**, que añade la capa fluida de alto nivel en `AbstractFilterBuilder` (`equalTo`, `iLike`, `between`, `withWhen`, ...), el overload compacto `withWhen(valor, (b, valor) -> ...)` y unifica la allowlist con `withFilterable(Class<?>)` / `withFilterable(Class<?>, FilterableModel)`.
* El parser de query params (`QueryParamsFilterParser`, `QueryParamsExpressionParser`) no cambia: sigue produciendo `FilterConditions` / `FilterExpression` de core, y la allowlist se valida al construir con el builder.

## Migración desde 1.0.0

| 1.0.0 | 2.0.0 |
| --- | --- |
| requiere `roony-specification-core` 1.1.0 | requiere `roony-specification-core` **2.0.0** |
| `io.github.roony11_1.specification.core.FilterCondition` | `io.github.roony11_1.specification.core.filter.FilterCondition` |
| `io.github.roony11_1.specification.core.FilterConditions` | `io.github.roony11_1.specification.core.filter.FilterConditions` |
| `io.github.roony11_1.specification.core.FilterOperator` | `io.github.roony11_1.specification.core.filter.FilterOperator` |
| `io.github.roony11_1.specification.core.FilterException` | `io.github.roony11_1.specification.core.exceptions.FilterException` |
| dos overloads `parse(params)` / `parse(params, aliases)` | añade `parse(params, aliases, IFilterParser)` |
| core 1.x `FilterParser.parseAndAdd(...)` interno | core 2.0.0 `IFilterParser.parse(...)` interno; no afecta si solo usas `QueryParamsFilterParser` |
| `estado=is_null` documentado | usar `estado=is_null:true` (sin `:` → `EQ 'is_null'`) |
| paquete `io.github.roony11_1.specification.queryparams` | sin cambios |

Si antes leías `FilterConditions` / `FilterCondition` del core, actualiza los imports a `core.filter.*` y aplica la migración 1.x → 2.0.0 de `roony-specification-core`. La sintaxis `operador:valor`, `in:`, `between:`, sintaxis nativa `|`, ignorados `page`/`size`/`sort` y aliases no cambian. Verificado contra `roony-specification-query-params` 1.0.0 y el `QueryParamsFilterParser` 2.0.0.

## Licencia

Este proyecto está disponible bajo la licencia MIT