package br.com.engine.record;

public class Record {
    private RecordStatus status;
    private Long key;
    private int valueSize;
    private String value;

    private Record(Long key, int valueSize, String value) {
        this.status = RecordStatus.ACTIVE;
        this.key = key;
        this.valueSize = valueSize; 
        this.value = value;
    }

    public static Record buildRecord(Long key, String value) {
        int valueSize = value.getBytes().length;
        return new Record(key, valueSize, value);
    }

    public RecordStatus getStatus() {
        return status;
    }

    public void setStatus(RecordStatus status) {
        this.status = status;
    }

    public Long getKey() {
        return key;
    }

    public int getValueSize() {
        return valueSize;
    }

    public void setValueSize(int valueSize) {
        this.valueSize = valueSize;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    // TODO: implementar buildFromJson
}
