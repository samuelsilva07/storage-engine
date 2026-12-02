package br.com.engine.operation;

import br.com.engine.record.Record;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.Map;

public record Operation (
        Long id,
        String type,
        Long key,
        String value
) {
    // construtor para operações de PUT: construtor padrão (all args)

    // construtor para operações de GET/DELETE: value = null

    private static Map<String, Object> buildOperationMap(String operationJson) {
        Gson jsonParser = new Gson();

        Type mapType = new TypeToken<Map<String, Object>>() {}.getType();
        return jsonParser.fromJson(operationJson, mapType);
    }

    public static Operation getFromJson(String operationJson) {
        Map<String, Object> operationMap = buildOperationMap(operationJson);

        Long id = ((Number) operationMap.get("id")).longValue();
        String op = operationMap.get("op").toString();
        Long key = ((Number) operationMap.get("key")).longValue();
        String value = (op.equals("put"))
                ? operationMap.get("value").toString()
                : null;
        return new Operation(id, op, key, value);
    }
}
