package br.com.engine.operation;

import br.com.engine.record.Record;

import java.util.Map;

public record Operation (
        Long id,
        String type,
        Long key,
        String value
) {
    // construtor para operações de PUT: construtor padrão (all args)

    // construtor para operações de GET/DELETE: value = null

    public static Operation getFromJson(Map<String, Object> operationMap) {
        Long id = ((Number) operationMap.get("id")).longValue();
        String op = operationMap.get("op").toString();
        Long key = ((Number) operationMap.get("key")).longValue();
        String value = (op.equals("put"))
                ? operationMap.get("value").toString()
                : null;
        return new Operation(id, op, key, value);
    }
}
