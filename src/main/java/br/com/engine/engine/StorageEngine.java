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
    private IResponseManager responseManager;
    private boolean operationSucceed = false;

    public StorageEngine(IDiskManager diskManager, IMapManager mapManager, IResponseManager responseManager) {
        this.diskManager = diskManager;
        this.mapManager = mapManager;
        this.responseManager = responseManager;
    }

    private void finishOperation(long key) {
        if (operationSucceed) responseManager.addOk(key);
        else responseManager.addNotFound(key);
    }

    private void finishOperation(long key, String value) {
        if (operationSucceed) responseManager.addValue(key, value);
        else responseManager.addNotFound(key);
    }

    @Override
    public boolean put(Long key, String value) {
        operationSucceed = false;
        Long address = (key == 1) ? 0L : mapManager.getAddress(key);
        Record record = Record.buildRecord(key, value);
        Long newAddress;

        try {
            newAddress = diskManager.put(record, address);
            mapManager.putAddress(record.key(), newAddress);
            operationSucceed = true;
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } finally {
            return operationSucceed;
        }
    }

    @Override
    public boolean get(Long key) {
        operationSucceed = false;
        String value = "";

        try {
            Long address = mapManager.getAddress(key);
            value = diskManager.get(address);
            operationSucceed = true;
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } catch (RecordNotFoundException r) {
            System.out.println("ERRO: " + r.getMessage());
        } finally {
            return operationSucceed;
        }
    }

    @Override
    public boolean delete(Long key) {
        operationSucceed = false;

        try {
            Long address = mapManager.getAddress(key);
            diskManager.delete(address);
            operationSucceed = true;
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } finally {
            return operationSucceed;
        }
    }

    @Override
    public boolean verify() {
        operationSucceed = false;
        // TODO: implementar!
        return operationSucceed;
    }
}
