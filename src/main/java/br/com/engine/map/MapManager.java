package br.com.engine.map;

import br.com.engine.disk.IDiskManager;
import br.com.engine.exception.AddressNotFoundException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MapManager implements IMapManager {
    private Map<Long, Long> addressMap; // chave -> endereço do registro no arquivo
    private final IDiskManager diskManager;

    public MapManager(IDiskManager diskManager) throws IOException {
        this.diskManager = diskManager;
        this.addressMap = new HashMap<>();
        loadFromDisk();
    }

    // monta a tabela com os registros ativos do disco (usado na inicialização)
    @Override
    public void loadFromDisk() throws IOException {
        setAddressMap(diskManager.makeActiveRecords());
    }

    @Override
    public void putAddress(Long key, Long address) {
        syncIfNeeded();
        addressMap.put(key, address);
    }

    // lança AddressNotFoundException se a chave não existir (not_found)
    @Override
    public Long getAddress(Long key) {
        syncIfNeeded();
        Long address = addressMap.get(key);
        if (address == null) {
            throw new AddressNotFoundException("chave " + key + " não possui endereço associado");
        }
        return address;
    }

    // usado no PUT, onde a chave não existir não é erro
    @Override
    public boolean containsAddress(Long key) {
        syncIfNeeded();
        return addressMap.containsKey(key);
    }

    @Override
    public void removeAddress(Long key) {
        syncIfNeeded();
        addressMap.remove(key);
    }

    @Override
    public void setAddressMap(Map<Long, Long> addressMap) {
        this.addressMap = (addressMap != null) ? addressMap : new HashMap<>();
    }

    @Override
    public List<Long> getAddressList() {
        if (addressMap.isEmpty()) throw new AddressNotFoundException("nenhum endereço foi encontrado");
        return new ArrayList<>(addressMap.values());
    }

    public int size() {
        return addressMap.size();
    }

    // recarrega a tabela quando o DiskManager compacta o arquivo (endereços mudam)
    private void syncIfNeeded() {
        if (!diskManager.getMapUpdateStatus()) {
            try {
                loadFromDisk();
            } catch (IOException e) {
                throw new UncheckedIOException("Erro ao recarregar a tabela de endereços do disco", e);
            }
        }
    }
}
