package br.com.engine.operation;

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
    private static Gson JSON_PARSER = new Gson();
    private static Type MAP_TYPE = new TypeToken<Map<String, Object>>() {}.getType();
    // construtor para operações de PUT: construtor padrão (all args)

    // construtor para operações de GET/DELETE: value = null

    private static Map<String, Object> buildOperationMap(String operationJson) {
        return JSON_PARSER.fromJson(operationJson, MAP_TYPE);
    }

    public static Operation getFromJson(String operationJson) {
        Map<String, Object> operationMap = buildOperationMap(operationJson);

        Long id = ((Number) operationMap.get("id")).longValue();
        String op = operationMap.get("op").toString();
        Long key = (op.equals("verify"))
                ? null  // operação verify não possui chave associada
                : ((Number) operationMap.get("key")).longValue();
        String value = (op.equals("put"))
                ? operationMap.get("value").toString()
                : null; // Operações de get/delete
        return new Operation(id, op, key, value);
    }
}
