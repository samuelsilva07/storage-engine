package br.com.engine.operation;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.math.BigDecimal;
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

    private static Long readLong(Object value, String field) {
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("Campo '" + field + "' deve ser um inteiro");
        }

        try {
            return new BigDecimal(value.toString()).longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException("Campo '" + field + "' deve ser um inteiro válido", e);
        }
    }

    public static Operation getFromJson(String operationJson) {
        if (operationJson == null || operationJson.isBlank()) {
            throw new IllegalArgumentException("JSON da operação não pode ser nulo ou vazio");
        }

        Map<String, Object> operationMap;
        try {
            operationMap = buildOperationMap(operationJson);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("JSON da operação está malformado", e);
        }
        if (operationMap == null) {
            throw new IllegalArgumentException("JSON da operação deve ser um objeto");
        }

        Long id = readLong(operationMap.get("id"), "id");
        if (id == null) {
            throw new IllegalArgumentException("Campo 'id' não pode ser nulo");
        }

        Object operationType = operationMap.get("op");
        if (!(operationType instanceof String op)) {
            throw new IllegalArgumentException("Campo 'op' deve ser uma string");
        }
        if (!op.equals("put") && !op.equals("get")
                && !op.equals("delete") && !op.equals("verify")) {
            throw new IllegalArgumentException("Tipo de operação desconhecido: " + op);
        }

        Long key = op.equals("verify") ? null : readLong(operationMap.get("key"), "key");
        if (!op.equals("verify") && key == null) {
            throw new IllegalArgumentException("Campo 'key' não pode ser nulo para uma operação " + op);
        }

        String value = null;
        if (op.equals("put")) {
            Object operationValue = operationMap.get("value");
            if (!(operationValue instanceof String)) {
                throw new IllegalArgumentException("Campo 'value' deve ser uma string para PUT");
            }
            value = (String) operationValue;
        }
        return new Operation(id, op, key, value);
    }
}
