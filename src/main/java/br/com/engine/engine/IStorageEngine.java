package br.com.engine.engine;

public interface IStorageEngine {

    void put(Long key, String value);

    void get(Long key);

    void delete(Long key);

    void verify();
}
