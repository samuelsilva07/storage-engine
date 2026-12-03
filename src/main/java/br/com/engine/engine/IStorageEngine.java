package br.com.engine.engine;

public interface IStorageEngine {

    void put(String fileOperation);

    void get(String fileOperation);

    void delete(String fileOperation);

    void verify();
}
