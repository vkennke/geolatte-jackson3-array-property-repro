Title: geolatte-geojson-jackson3: Feature `properties` with array/object values fail to deserialize (JsonNodeException on `asString()`)

---

## Summary

Deserializing a GeoJSON `Feature` whose `properties` contains a non-scalar value
(a JSON array or a nested object) fails under the Jackson 3 module:

```
tools.jackson.databind.exc.JsonNodeException:
  'ArrayNode' method `asString()` cannot coerce value [...(N elements)]
  to `java.lang.String`: value type not coercible
```

Any `FeatureCollection` / `Feature` with array- or object-valued properties is therefore
undeserializable. (Booleans and doubles are silently degraded to strings by the same code
path, but do not throw.)

## Why I think this is a bug rather than intended behaviour

I might be missing an intended constraint here — please correct me if `properties` is meant
to hold scalar values only. A few things make me think arbitrary values are intended:

- **Round-trip asymmetry.** The serializer writes the whole properties map through the
  `ObjectMapper`: `GeoJsonFeatureWriter` calls `writePojoProperty("properties",
  feature.getProperties())`, so nested arrays/objects are emitted fine — but the
  deserializer cannot read them back. Serialization and deserialization seem asymmetric here.
- **API contract.** `Feature#getProperties()` returns `Map<String, Object>`, which suggests
  values can be arbitrary objects, not only scalars/strings.
- **Spec.** RFC 7946 defines a Feature's `properties` as any JSON object, so array- and
  object-valued members are valid GeoJSON.
- **Reader intent.** The reader already branches on type
  (`canConvertToInt() ? asInt() : asText()`), i.e. it tries to preserve value types;
  arrays/objects/booleans/doubles just aren't handled yet.

If this is actually by design, it would help to document the restriction (and ideally fail
with a clearer message than the Jackson coercion error).

## Root cause

`geolatte-geojson-core` `GeoJsonFeatureReader.read(JsonTreeNode)` coerces every non-int
property value via the string accessor:

```java
if (valueNode.canConvertToInt()) {
    value = valueNode.asInt();
} else {
    value = valueNode.asText();   // -> JsonNode.asString() in the Jackson 3 adapter
}
```

For a container node `canConvertToInt()` is `false`, so it falls into the text branch.
Under Jackson 2, `ArrayNode/ObjectNode.asText()` returned `""` silently (lossy, but no
error). Under Jackson 3, `asString()` performs strict coercion and throws
`JsonNodeException` for container nodes. The same accessor is used for the `id` field for
non-long ids.

## Reproduction

Minimal Maven project attached/linked. Inline equivalent:

```java
String geoJson = """
        {
          "type": "FeatureCollection",
          "features": [
            { "type": "Feature",
              "geometry": { "type": "Point", "coordinates": [8.5, 47.4] },
              "properties": { "name": "x", "stopoverIds": [0, 1, 2, 3, 4] } }
          ]
        }
        """;

JsonMapper mapper = JsonMapper.builder()
        .addModule(new org.geolatte.geom.json.jackson3.GeolatteGeomModule())
        .build();

mapper.readValue(geoJson, FeatureCollection.class); // throws JsonNodeException
```

Affects `geolatte-geojson-jackson3` 2.0 (and current `master`).

## Expected

A `Feature` with array/object properties deserializes without error, ideally preserving the
structured value (array -> `List`, object -> `Map`) so that `getProperties()` round-trips
with what the serializer writes.

## Suggested fix

In `GeoJsonFeatureReader`, map each property value to its natural Java type instead of
`asText()`-ing everything: handle `isArray()` / `isObject()` by converting the subtree to a
`List` / `Map`, handle boolean and double explicitly, and fall back to the string accessor
only for genuine text/null nodes. At minimum, container nodes must not be passed to the
string accessor under Jackson 3.
