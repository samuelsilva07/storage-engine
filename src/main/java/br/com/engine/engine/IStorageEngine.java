package br.com.engine.engine;

public interface IStorageEngine {

    boolean put(Long key, String value);

    boolean get(Long key);

    boolean delete(Long key);

    boolean verify();
}
