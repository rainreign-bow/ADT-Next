package com.adtnext.engine;

/** Kesalahan yang pesannya cukup ditampilkan ke pengguna. */
public class Fail extends RuntimeException {
    public Fail(String message) {
        super(message);
    }
}
