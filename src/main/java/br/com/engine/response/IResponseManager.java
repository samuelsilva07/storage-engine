package br.com.engine.response;

import br.com.engine.record.Record;

import java.util.List;

public interface IResponseManager {
    void addOk(Long id);
    void addValue(Long id, String value);
    void addNotFound(Long id);
    public void addInternalError(Long id);
    void addRecords(Long id, List<Record> records);
}
