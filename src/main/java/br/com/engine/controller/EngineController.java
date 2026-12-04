package br.com.engine.controller;

import br.com.engine.engine.IStorageEngine;
import br.com.engine.log.ILogManager;
import br.com.engine.operation.Operation;
import br.com.engine.response.IResponseManager;

public class EngineController implements IEngineController {
    private ILogManager logManager;
    private IStorageEngine storageEngine;
    private IResponseManager responseManager;

    public EngineController(ILogManager logManager, IStorageEngine storageEngine, IResponseManager responseManager) {
        this.logManager = logManager;
        this.storageEngine = storageEngine;
        this.responseManager = responseManager;
    }

    @Override
    public void runOperation(String fileOperation) {
        Operation operation = logManager.addOperation(fileOperation);
        if (execute(operation)) buildSucessResponse(operation.type(), operation.id(), operation.value());
        else buildErrorResponse(operation.type(), operation.id());
    }

    private boolean execute(Operation operation) {
        switch (operation.type()) {
            case "put"      -> { return storageEngine.put(operation.key(), operation.value()); }
            case "get"      -> { return storageEngine.get(operation.key()); }
            case "delete"   -> { return storageEngine.delete(operation.key()); }
            case "verify"   -> { return storageEngine.verify(); }
        }
        return false;
    }

    private void buildSucessResponse(String type, Long id, String value) {
        if (type.equals("get")) responseManager.addValue(id, value);
        else responseManager.addOk(id);
    }

    private void buildErrorResponse(String type, Long id) {
        if (type.equals("put")) responseManager.addInternalError(id);
        else responseManager.addNotFound(id);
    }
}