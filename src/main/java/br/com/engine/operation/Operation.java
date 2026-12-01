package br.com.engine.operation;

import br.com.engine.record.Record;

import java.util.Map;

public record Operation (
        Long id,
        String type,
        long key,
        String value
) {
    // construtor para operações de PUT: construtor padrão (all args)

    // construtor para operações de GET/DELETE
    public Operation(Long id, String type, Long key) {
        this(id, type, key, null);
    }

    public static Operation getFromJson(Map<String, Object> operationMap) {
        Long id = ((Number) operationMap.get("id")).longValue();
        String op = operationMap.get("op").toString();
        Long key = ((Number) operationMap.get("key")).longValue();
        if (op.equals("put")) {
            String value = operationMap.get("value").toString();
            return new Operation(id, op, key, value);
        } else { // operações GET/DELETE
            return new Operation(id, op, key);
        }
    }
}
