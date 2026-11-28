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
* Allowlist de campos filtrables vía `IFilterParser` inyectable (sin allowlist nativa; ver [Restringir qué campos son filtrables](#restringir-qué-campos-son-filtrables)).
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
    <version>2.0.0</version>
</dependency>
```

Requiere Java 21. Esta versión requiere `roony-specification-core` 2.0.0; si no estás publicando, asegúrate de tener instalado el core 2.0.0 (`mvn clean install -Dgpg.skip=true` en `roony-specification-core`, o añádelo explícitamente con `<version>2.0.0</version>`).

> 2.0.0 todavía no está publicada en Maven Central (límite mensual de publicación).
> Mientras tanto puede instalarse localmente desde el repositorio:
>
> ```powershell
> git clone https://github.com/Roony11-1/roony-specification-query-params.git
> cd roony-specification-query-params
> mvn clean install -Dgpg.skip=true
> ```
>
> (requiere tener core 2.0.0 instalado primero)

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

El módulo expone tres métodos principales:

```java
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
```

El segundo método permite proporcionar un conjunto de aliases para transformar los nombres recibidos desde la API.

El tercero además permite inyectar un parser propio (`io.github.roony11_1.specification.core.parser.IFilterParser`); `null` se rechaza. El parser por defecto es `DefaultFilterParser.withDefaults()`, que es extensible con sintaxis propias:

```java
IFilterParser parser = DefaultFilterParser.withDefaults();

FilterConditions conditions =
        QueryParamsFilterParser.parse(params, aliases, parser);
```

### Restringir qué campos son filtrables

Por defecto, **toda clave del `Map` que no sea `page`/`size`/`sort`** (y cualquier `alias`, renombrado a su campo interno) genera una condición; **no hay allowlist integrada**. Un campo existente en la entidad pero no querido sí se filtra; un campo inexistente no se ignora, falla más adelante (`FilterException INVALID_FIELD` en el adaptador o `InMemoryFilter`).

Como `IFilterParser` es extensible, se **envuelve** el parser por defecto para aceptar solo un conjunto de campos, sin tocar la librería:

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

Detalles:

* `field` llega **ya resuelto por alias**: lista los **nombres internos** (`nombre`, `precio`, `direccion.ciudad`…), no los alias externos. Un alias no puede saltarse la restricción; el ejemplo `"cat" -> "categoria"` exige `filterable` con `categoria`.
* `page`, `size`, `sort` ya se excluyen antes; no hace falta incluirlos ni restringirlos.
* Campo **no filtrable** → **estricto**: `FilterException(FilterErrorCode.INVALID_FIELD)` (mapear a HTTP 400); **leniente**: `Optional.empty()` para omitirlo en silencio.
* Campo permitido pero **inexistente** en la entidad → sigue fallando después en el adaptador de persistencia / `InMemoryFilter`, no aquí.
* **Rutas anidadas** `a.b`: decidir si se permite solo el campo completo `a.b` o también la raíz `a`. Actualmente `field` llega íntegro (`direccion.ciudad`).
* La protección aplica a la **entrada** (qué condiciones se generan). Si un campo permitido expone un operador sensible (`LIKE`, rango…), restringir `FilterOperator` dentro del wrapper (`filterableOps`) o aplicar política en la capa de persistencia; no es control de acceso por sí sola.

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
2.0.0
```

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