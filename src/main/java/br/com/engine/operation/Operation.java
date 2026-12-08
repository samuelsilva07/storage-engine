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

    private static boolean checkOperationData(Long id, String type, Long key, String value) {
        try {
            return id != null
                    && (type != null || type.isBlank())
                    && switch (type) {
                        case "put" -> key != null && value != null;
                        case "get", "delete" -> key != null;
                        case "verify" -> true;
                        default -> false;
                    };
        } catch (RuntimeException e) {
            return false;
        }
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
        if (checkOperationData(id, op, key, value)) return new Operation(id, op, key, value);
        throw new IllegalArgumentException("operação apresenta dados inválidos");
    }
}
