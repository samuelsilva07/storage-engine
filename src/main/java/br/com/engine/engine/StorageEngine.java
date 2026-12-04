package br.com.engine.engine;

import br.com.engine.disk.IDiskManager;
import br.com.engine.exception.AddressNotFoundException;
import br.com.engine.exception.RecordNotFoundException;
import br.com.engine.log.ILogManager;
import br.com.engine.map.IMapManager;
import br.com.engine.operation.Operation;
import br.com.engine.record.Record;
import br.com.engine.response.IResponseManager;

import java.io.File;
import java.io.IOException;

public class StorageEngine implements IStorageEngine {
    private IDiskManager diskManager;
    private IMapManager mapManager;
    private ILogManager logManager;
    private IResponseManager responseManager;
    private boolean operationIsFinished = false;

    public StorageEngine(IDiskManager diskManager, IMapManager mapManager, IResponseManager responseManager) {
        this.diskManager = diskManager;
        this.mapManager = mapManager;
        this.responseManager = responseManager;
    }

    // TODO: criar classe antes da engine para receber as linhas (switch para chamar StorageEngine)
    private Operation startOperation(String fileOperation) {
        operationIsFinished = false;
        return logManager.addOperation(fileOperation);
    }

    private void finishOperation(long id) {
        if (operationIsFinished) responseManager.addOk(id);
        else responseManager.addNotFound(id);
    }

    private void finishOperation(long id, String value) {
        if (operationIsFinished) responseManager.addValue(id, value);
        else responseManager.addNotFound(id);
    }

    @Override
    public void put(Long key, String value) {
        Long address = (key == 1) ? 0L : mapManager.getAddress(key);
        Record record = Record.buildRecord(key, value);
        Long newAddress = -1L;

        try {
            newAddress = diskManager.put(record, address);
            mapManager.putAddress(record.key(), newAddress);
            operationIsFinished = true;
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } finally {
            finishOperation(key);
        }
    }

    @Override
    public void get(Long key) {
        String value = "";
        try {
            Long address = mapManager.getAddress(key);
            value = diskManager.get(address);
            operationIsFinished = true;
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } catch (RecordNotFoundException r) {
            System.out.println("ERRO: " + r.getMessage());
        } finally {
            finishOperation(key, value);
        }
    }

    @Override
    public void delete(Long key) {
        try {
            Long address = mapManager.getAddress(key);
            diskManager.delete(address);
            operationIsFinished = true;
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } finally {
            finishOperation(key);
        }
    }

    @Override
    public void verify() {
        // TODO: implementar!
    }
}
