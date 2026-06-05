# geolatte json-jackson3 — array/object property repro

Minimal Maven project that reproduces a regression in **`geolatte-geojson-jackson3`**:
a GeoJSON `Feature` whose `properties` contains an **array** (or nested object) value
cannot be deserialized under Jackson 3.

## Symptom

```
tools.jackson.databind.exc.JsonNodeException:
  'ArrayNode' method `asString()` cannot coerce value [...(5 elements)]
  to `java.lang.String`: value type not coercible
```

## Root cause

`geolatte-geojson-core` `GeoJsonFeatureReader.read(JsonTreeNode)` coerces every non-int
property value through the string accessor:

```java
if (valueNode.canConvertToInt()) {
    value = valueNode.asInt();
} else {
    value = valueNode.asText();   // -> JsonNode.asString() in the Jackson 3 adapter
}
```

For an array/object node `canConvertToInt()` is `false`, so it falls into the text branch.
Under Jackson 2, `ArrayNode/ObjectNode.asText()` returned `""` silently. Under Jackson 3,
`asString()` performs strict coercion and throws `JsonNodeException` for container nodes,
so the whole `FeatureCollection` fails to deserialize. (The `id` branch has the same issue
for non-long ids, and booleans/doubles are silently degraded to strings.)

## Run

```bash
mvn test
```

Expected result:

| Test | Outcome |
| --- | --- |
| `scalarPropertiesDeserialize` | **passes** — geometry, CRS and scalar properties all work |
| `arrayValuedPropertyDeserializes` | **fails** — throws the `JsonNodeException` shown above |

The only difference between the two tests is a single property value (scalar `3` vs. the
array `[0,1,2,3,4]`), which isolates the trigger unambiguously.

## Versions

`geolatte-geojson-jackson3` 2.0 (published to Maven Central on 2026-05-13), which pulls in
`geolatte-geojson-core` 2.0 and `geolatte-geom` 1.12 transitively. Jackson 3.1.1, JUnit
Jupiter 5.11.4, JDK 17.

> **Note:** `jackson-databind` is declared `optional` in the geolatte-geojson-jackson3 POM,
> so it is not resolved transitively and must be declared by the consumer (this `pom.xml`
> already does). All artifacts resolve from Maven Central; no local build is required.

## Suggested fix

In `GeoJsonFeatureReader`, map each property value to its natural Java type instead of
`asText()`-ing everything: handle `isArray()` / `isObject()` by converting the subtree to a
`List` / `Map`, handle booleans and doubles explicitly, and fall back to the string accessor
only for genuine text/null nodes. At minimum, container nodes must not be passed to the
string accessor under Jackson 3.
