package com.example.myapplication;

import java.util.Locale;
import java.util.regex.Pattern;

/** Input rules for sign-up / sign-in. Pure Java so it can be unit tested on the JVM. */
public final class AuthValidator {

    public static final int MIN_PASSWORD_LENGTH = 8;

    // UCF NID style or name style: letters/digits/dots/underscores/hyphens before @ucf.edu (also knights.ucf.edu)
    private static final Pattern UCF_EMAIL =
            Pattern.compile("^[a-z0-9._%+-]+@(knights\\.)?ucf\\.edu$");

    private AuthValidator() { }

    /** Trims and lower-cases so "Alex@UCF.edu " and "alex@ucf.edu" are the same account. */
    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.US);
    }

    public static boolean isValidUcfEmail(String email) {
        return UCF_EMAIL.matcher(normalizeEmail(email)).matches();
    }

    public static boolean isStrongEnoughPassword(String password) {
        return password != null && password.length() >= MIN_PASSWORD_LENGTH;
    }
}
