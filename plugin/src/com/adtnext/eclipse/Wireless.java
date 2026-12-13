package com.adtnext.eclipse;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Debug lewat Wi-Fi: semua perintah adb dijalankan di sini. Tanpa UI. */
public final class Wireless {
    public static final String PAIRING = "_adb-tls-pairing";
    public static final String CONNECT = "_adb-tls-connect";
    private static final Pattern SERVICE = Pattern.compile("^(.+?)\\s+(_adb[\\w-]*)\\._tcp\\.?\\s+([\\d.]+:\\d+)\\s*$");

    public record Service(String name, String type, String address) {
    }

    private final String adb;

    public Wireless(String adb) {
        this.adb = adb;
    }

    /**
     * Output lewat file sementara: server adb yang baru menyala mewarisi pipe, sehingga pembacaan
     * langsung bisa menggantung di Windows.
     */
    String run(int seconds, String... arguments) throws IOException {
        List<String> command = new ArrayList<>(List.of(adb));
        command.addAll(Arrays.asList(arguments));
        File out = Files.createTempFile("adtnext-adb", ".txt").toFile();
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(out).start();
            if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("adb " + arguments[0] + " tidak merespons.");
            }
            return new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Dibatalkan");
        } finally {
            out.delete();
        }
    }

    public void start() throws IOException {
        run(30, "start-server");
    }

    public List<String> devices() throws IOException {
        List<String> serials = new ArrayList<>();
        for (String line : run(20, "devices").split("\\R")) {
            String[] parts = line.split("\t");
            if (parts.length == 2 && parts[1].trim().equals("device")) {
                serials.add(parts[0]);
            }
        }
        return serials;
    }

    public static boolean isWireless(String serial) {
        return serial.contains(CONNECT) || serial.matches("[\\d.]+:\\d+");
    }

    public List<Service> services() throws IOException {
        return parseServices(run(20, "mdns", "services"));
    }

    static List<Service> parseServices(String output) {
        List<Service> result = new ArrayList<>();
        for (String line : output.split("\\R")) {
            Matcher m = SERVICE.matcher(line.trim());
            if (m.matches()) {
                result.add(new Service(m.group(1).trim(), m.group(2), m.group(3)));
            }
        }
        return result;
    }

    /** Kode keluar adb tidak bisa dipercaya untuk pair/connect, jadi teksnya yang diperiksa. */
    public void pair(String address, String code) throws IOException {
        String out = run(30, "pair", address, code);
        if (!out.contains("Successfully paired")) {
            throw new IOException("Pairing gagal: " + out.trim());
        }
    }

    public void connect(String address) throws IOException {
        String out = run(20, "connect", address).trim();
        if (!out.contains("connected to") || out.contains("failed") || out.contains("cannot")) {
            throw new IOException("Tidak bisa tersambung: " + out);
        }
    }

    public void disconnect(String serial) throws IOException {
        run(20, "disconnect", serial);
    }

    /**
     * Menyambungkan HP yang sudah pernah dipasangkan (terlihat lewat mDNS) atau alamat yang tersimpan.
     * Tidak melakukan apa-apa kalau sudah ada HP yang tersambung lewat Wi-Fi.
     */
    public void autoConnect(Set<String> saved) throws IOException {
        start();
        if (devices().stream().anyMatch(Wireless::isWireless)) {
            return;
        }
        Set<String> addresses = new LinkedHashSet<>();
        for (Service s : services()) {
            if (s.type().equals(CONNECT)) {
                addresses.add(s.address());
            }
        }
        addresses.addAll(saved);
        for (String address : addresses) {
            try {
                connect(address);
                if (devices().stream().anyMatch(Wireless::isWireless)) {
                    return;
                }
            } catch (IOException e) {
                // HP mati atau beda jaringan: coba alamat berikutnya.
            }
        }
    }

    static String random(int length) {
        String chars = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < length; i++) {
            b.append(chars.charAt(random.nextInt(chars.length())));
        }
        return b.toString();
    }

    /** Isi QR yang dibaca menu "Pair device with QR code" di Android 11+. */
    static String qrText(String name, String password) {
        return "WIFI:T:ADB;S:" + name + ";P:" + password + ";;";
    }

    /** Menunggu HP memindai QR, lalu memasangkan. */
    public void awaitQr(String name, String password, int seconds, BooleanSupplier cancelled)
            throws IOException {
        start();
        long end = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < end && !cancelled.getAsBoolean()) {
            for (Service s : services()) {
                if (s.type().equals(PAIRING) && s.name().equals(name)) {
                    pair(s.address(), password);
                    return;
                }
            }
            pause(1000);
        }
        throw new IOException("QR belum dipindai, atau mDNS diblokir jaringan/firewall. "
                + "Coba \"Pair dengan kode\".");
    }

    /** Setelah pairing, tunggu HP muncul. */
    public void awaitDevice(BooleanSupplier cancelled) throws IOException {
        for (int i = 0; i < 8 && !cancelled.getAsBoolean(); i++) {
            autoConnect(Set.of());
            if (devices().stream().anyMatch(Wireless::isWireless)) {
                return;
            }
            pause(1000);
        }
        throw new IOException("Sudah dipasangkan tetapi belum tersambung. Coba \"Cari dan sambungkan\".");
    }

    /** Android 10 ke bawah (juga bisa untuk yang baru): butuh USB sekali. Mengembalikan alamat HP. */
    public String fromUsb(String serial) throws IOException {
        String out = run(20, "-s", serial, "shell", "ip", "-f", "inet", "addr", "show", "wlan0");
        Matcher m = Pattern.compile("inet ([\\d.]+)").matcher(out);
        if (!m.find()) {
            // Android lama tidak selalu punya perintah "ip".
            out = run(20, "-s", serial, "shell", "getprop", "dhcp.wlan0.ipaddress");
            m = Pattern.compile("(\\d+\\.\\d+\\.\\d+\\.\\d+)").matcher(out);
            if (!m.find()) {
                throw new IOException("IP HP tidak ditemukan. Pastikan Wi-Fi HP menyala.");
            }
        }
        String address = m.group(1) + ":5555";
        run(20, "-s", serial, "tcpip", "5555");
        IOException last = null;
        for (int i = 0; i < 5; i++) {
            pause(1000);
            try {
                connect(address);
                return address;
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    private static void pause(long millis) throws IOException {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Dibatalkan");
        }
    }
}
