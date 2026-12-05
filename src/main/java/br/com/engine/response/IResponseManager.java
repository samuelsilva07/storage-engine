package br.com.engine.response;

import br.com.engine.record.Record;

import java.util.List;

public interface IResponseManager {
    void buildPutResponse(boolean operationSucceed, Long id);
    void buildGetResponse(boolean operationSucceed, Long id, String value);
    void buildDeleteResponse(boolean operationSucceed, Long id);
    void buildVerifyResponse(boolean operationSucceed, Long id);
}
