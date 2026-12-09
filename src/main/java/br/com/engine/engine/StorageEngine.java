package br.com.engine.engine;

import br.com.engine.disk.DiskManager;
import br.com.engine.disk.IDiskManager;
import br.com.engine.exception.AddressNotFoundException;
import br.com.engine.exception.RecordNotFoundException;
import br.com.engine.map.IMapManager;
import br.com.engine.map.MapManager;
import br.com.engine.record.Record;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class StorageEngine implements IStorageEngine {
    private final IDiskManager diskManager;
    private final IMapManager mapManager;
    private boolean operationSucceed = false;

    public StorageEngine() throws IOException {
        this.diskManager = new DiskManager("data/");
        this.mapManager = new MapManager(diskManager);
    }

    @Override
    public boolean put(Long key, String value) {
        operationSucceed = false;
        Long address = (mapManager.containsAddress(key))
                ? mapManager.getAddress(key)
                : null;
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
    public String get(Long key) {
        operationSucceed = false;
        String value = "";

        try {
            Long address = mapManager.getAddress(key);
            value = diskManager.get(address);
            operationSucceed = (value != null);
        } catch (IOException e) {
            System.out.println("ERRO: houve um problema ao acessar o arquivo em disco.");   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } catch (RecordNotFoundException r) {
            System.out.println("ERRO: " + r.getMessage());
        } finally {
            return (operationSucceed) ? value : null;
        }
    }

    @Override
    public boolean delete(Long key) {
        operationSucceed = false;

        try {
            Long address = mapManager.getAddress(key);
            operationSucceed = diskManager.delete(address);
            mapManager.removeAddress(key);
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
        int invalidAddressAmount = -1;

        try {
            List<Long> corrAddressList = new ArrayList<>();
            invalidAddressAmount = diskManager.verify(corrAddressList);
            operationSucceed = (invalidAddressAmount == 0);
            if(invalidAddressAmount > 0) {
                System.out.println("Endereços corrompidos:");
                for(Long address : corrAddressList){
                    System.out.println(address);
                }
            }
        } catch (IOException e) {
            System.out.println("ERRO: " + e.getMessage());   // TODO: adicionar mensagem descritiva
        } catch (AddressNotFoundException a) {
            System.out.println("ERRO: " + a.getMessage());
        } finally {
            return (invalidAddressAmount == 0);
        }
    }
}
