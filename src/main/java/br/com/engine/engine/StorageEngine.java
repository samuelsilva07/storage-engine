package br.com.engine.engine;

import br.com.engine.disk.IDiskManager;
import br.com.engine.exception.AddressNotFoundException;
import br.com.engine.exception.RecordNotFoundException;
import br.com.engine.log.ILogManager;
import br.com.engine.map.IMapManager;
import br.com.engine.operation.Operation;
import br.com.engine.record.Record;

import java.io.File;
import java.io.IOException;

public class StorageEngine implements IStorageEngine {
    private File responseFile;          // arquivo .jsonl para os resultados das operações
    private IDiskManager diskManager;
    private IMapManager mapManager;
    private ILogManager logManager;

    public StorageEngine(File responseFile, IDiskManager diskManager, IMapManager mapManager, ILogManager logManager) {
        this.responseFile = responseFile;
        this.diskManager = diskManager;
        this.mapManager = mapManager;
        this.logManager = logManager;
    }

    @Override
    public void put(String fileOperation) {
        Operation operation = logManager.addOperation(fileOperation);
        Long address = (operation.id() == 1) ? 0L : mapManager.getAddress(operation.key());

        Record record = Record.buildRecord(
                operation.key(),
                operation.value()
        );
        Long newAddress = Long.MIN_VALUE;
        try {
            newAddress = diskManager.put(record, address);
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        }

        if (address != newAddress) mapManager.putAddress(record.key(), newAddress);

        // TODO: definir como adicionar a resposta no arquivo
    }

    @Override
    public void get(String fileOperation) {
        Operation operation = logManager.addOperation(fileOperation);
        String value = "";
        try {
            Long address = mapManager.getAddress(operation.key());
            value = diskManager.get(address);
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } catch (RecordNotFoundException r) {
            System.out.println("ERRO: " + r.getMessage());
        }

        // TODO: definir como adicionar a resposta no arquivo
    }

    @Override
    public void delete(String fileOperation) {
        Operation operation = logManager.addOperation(fileOperation);
        try {
            Long address = mapManager.getAddress(operation.key());
            diskManager.delete(address);
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } catch (RecordNotFoundException r) {
            System.out.println("ERRO: " + r.getMessage());
        }

        // TODO: definir como adicionar a resposta no arquivo
    }

    @Override
    public void verify() {
        // TODO: verificar operação
    }
}
