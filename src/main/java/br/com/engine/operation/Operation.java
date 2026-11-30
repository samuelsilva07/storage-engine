package br.com.engine.operation;

import br.com.engine.record.Record;

import java.util.Map;

public record Operation (
        Long id,
        String type,
        Record record,
        long key
) {
    // construtor para operações de GET/DELETE
    public Operation(Long id, String type, Long key) {
        this(id, type, null, key);
    }

    // construtor para operações de PUT
    public Operation(Long id, String type, Long key, String value) {
        this(id, type, Record.buildRecord(key, value), key);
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
