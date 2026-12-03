package br.com.engine.record;

public record Record(
        RecordStatus status,
        Long key,
        int valueSize,
        String value
) {

    public static Record buildRecord(Long key, String value) {
        int valueSize = value.getBytes().length;
        return new Record(RecordStatus.ACTIVE, key, valueSize, value);
    }
}
