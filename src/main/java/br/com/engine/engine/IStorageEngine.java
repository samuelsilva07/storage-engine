package br.com.engine.engine;

public interface IStorageEngine<T> {
    void put(T key);
    void get(T key);
    void delete(T key);
}
