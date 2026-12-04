package br.com.engine.request;

import br.com.engine.engine.IStorageEngine;
import br.com.engine.log.ILogManager;
import br.com.engine.operation.Operation;

public interface IRequestManager {
    void startOperation(String fileOperation);
}
