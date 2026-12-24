package com.writeimage.testing.cucumber;

import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

public class TestData<T> {
  private Map<String, T> data = new HashMap<>();

  public TestData(String resource, Class<T> valueType) {
    this(
        resource,
        new TypeReference<T>() {
          @Override
          public Type getType() { // java.lang.reflect.Type
            return valueType;
          }
        });
  }

  public TestData(String resource, TypeReference<T> valueType) {
    JsonMapper mapper = new JsonMapper();
    TypeFactory types = mapper.getTypeFactory();
    JavaType mapType =
        types.constructMapType(
            LinkedHashMap.class, types.constructType(String.class), types.constructType(valueType));
    data = mapper.readValue(getClass().getResourceAsStream(resource), mapType);
  }

  public T get(String key) {
    return data.get(key);
  }

  public Set<String> keys() {
    return data.keySet();
  }
}
