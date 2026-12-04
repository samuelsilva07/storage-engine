package br.com.engine.request;

import br.com.engine.engine.IStorageEngine;
import br.com.engine.log.ILogManager;
import br.com.engine.operation.Operation;

public class RequestManager implements IRequestManager {
    private ILogManager logManager;
    private IStorageEngine storageEngine;

    public RequestManager(ILogManager logManager, IStorageEngine storageEngine) {
        this.logManager = logManager;
        this.storageEngine = storageEngine;
    }

    private void execute(Operation operation) {
        switch (operation.type()) {
            case "put"      -> storageEngine.put(operation.key(), operation.value());
            case "get"      -> storageEngine.get(operation.key());
            case "delete"   -> storageEngine.delete(operation.key());
            case "verify"   -> storageEngine.verify();
        }
    }

    @Override
    public void startOperation(String fileOperation) {
        Operation operation = logManager.addOperation(fileOperation);
        execute(operation);
    }
}