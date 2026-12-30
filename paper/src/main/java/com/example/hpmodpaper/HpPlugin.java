package com.example.hpmodpaper;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Sisi server HP Mod untuk Paper. Format paket sama dengan Net.java di mod Fabric. */
public class HpPlugin extends JavaPlugin implements Listener, PluginMessageListener {
    private static final String MSG = "hpmod:msg";
    private static final String AUDIO = "hpmod:audio";
    private static final int FRAME = 320;
    private static final double VOICE_RANGE = 48;

    private static final class Call {
        UUID caller, callee;
        String mode;
        boolean active;
        int seconds;
        UUID other(UUID me) { return me.equals(caller) ? callee : caller; }
    }

    private final Map<UUID, Call> calls = new HashMap<>();
    private final Map<UUID, String> lastPm = new HashMap<>();
    private final Set<UUID> holders = new LinkedHashSet<>();
    private File inboxFile;
    private YamlConfiguration inbox;

    @Override
    public void onEnable() {
        for (String channel : new String[]{MSG, AUDIO}) {
            getServer().getMessenger().registerIncomingPluginChannel(this, channel, this);
            getServer().getMessenger().registerOutgoingPluginChannel(this, channel);
        }
        getServer().getPluginManager().registerEvents(this, this);
        inboxFile = new File(getDataFolder(), "pesan.yml");
        inbox = YamlConfiguration.loadConfiguration(inboxFile);
        getServer().getScheduler().runTaskTimer(this, () -> {
            List<UUID> expired = new ArrayList<>();
            for (Call c : new HashSet<>(calls.values())) {
                if (!c.active && ++c.seconds > 30) expired.add(c.caller);
            }
            expired.forEach(id -> hangup(id, "Tidak dijawab"));
        }, 20, 20);
    }

    // ---------- event ----------

    /** Dipanggil saat mod di sisi pemain siap menerima paket. */
    @EventHandler
    public void onChannel(PlayerRegisterChannelEvent e) {
        if (!e.getChannel().equals(MSG)) return;
        Player p = e.getPlayer();
        getServer().getScheduler().runTaskLater(this, () -> sync(p), 10);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        hangup(id, "Lawan bicara keluar");
        if (holders.remove(id)) sendHolders();
        getServer().getScheduler().runTask(this, this::sendOnline);
    }

    // ---------- paket masuk ----------

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (channel.equals(MSG)) {
                String type = readString(in), a = readString(in), b = readString(in);
                switch (type) {
                    case "sync" -> sync(player);
                    case "phone" -> {
                        boolean changed = a.equals("1") ? holders.add(player.getUniqueId()) : holders.remove(player.getUniqueId());
                        if (changed) sendHolders();
                    }
                    case "chat" -> chat(player, a, b);
                    case "call" -> call(player, a, b.equals("video") ? "video" : "voice");
                    case "accept" -> accept(player);
                    case "hangup" -> hangup(player.getUniqueId(), "Panggilan diakhiri");
                    default -> { }
                }
            } else if (channel.equals(AUDIO)) {
                in.readLong();
                in.readLong();
                in.readFloat();
                if (readVarInt(in) != FRAME) return;
                byte[] frame = new byte[FRAME];
                in.readFully(frame);
                relay(player, frame);
            }
        } catch (IOException ex) {
            getLogger().warning("Paket rusak dari " + player.getName());
        }
    }

    // ---------- command ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        switch (command.getName()) {
            case "pm" -> {
                if (args.length < 2) return false;
                chat(p, args[0], String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            case "r" -> {
                if (args.length < 1) return false;
                String to = lastPm.get(p.getUniqueId());
                if (to == null) p.sendMessage("Belum ada yang bisa dibalas.");
                else chat(p, to, String.join(" ", args));
            }
            case "call", "videocall" -> {
                if (args.length != 1) return false;
                call(p, args[0], command.getName().equals("videocall") ? "video" : "voice");
            }
            case "jawab" -> accept(p);
            case "tolak", "tutup" -> hangup(p.getUniqueId(), "Panggilan diakhiri");
            default -> { return false; }
        }
        return true;
    }

    // ---------- logika ----------

    private boolean hasMod(Player p) {
        return p != null && p.getListeningPluginChannels().contains(MSG);
    }

    private void sync(Player p) {
        if (!p.isOnline()) return;
        sendOnline();
        sendHolders();
        String key = p.getName().toLowerCase(Locale.ROOT);
        List<String> saved = inbox.getStringList(key);
        if (saved.isEmpty() || !hasMod(p)) return;
        for (String line : saved) {
            String[] parts = line.split("\t", 2);
            if (parts.length == 2) send(p, "chat", parts[0], parts[0] + ": " + parts[1]);
        }
        inbox.set(key, null);
        saveInbox();
    }

    private void sendOnline() {
        for (Player to : getServer().getOnlinePlayers()) {
            List<String> names = new ArrayList<>();
            for (Player p : getServer().getOnlinePlayers()) {
                if (p != to) names.add(p.getName());
            }
            send(to, "online", String.join(",", names), "");
        }
    }

    private void sendHolders() {
        String ids = String.join(",", holders.stream().limit(50).map(UUID::toString).toList());
        getServer().getOnlinePlayers().forEach(p -> send(p, "holders", ids, ""));
    }

    private void chat(Player from, String to, String text) {
        text = text.strip();
        if (text.isEmpty() || text.length() > 200 || !to.matches("[A-Za-z0-9_]{1,16}")) return;
        Player target = getServer().getPlayerExact(to);
        send(from, "chat", to, "Kamu: " + text);
        if (target == null) {
            String key = to.toLowerCase(Locale.ROOT);
            List<String> saved = new ArrayList<>(inbox.getStringList(key));
            if (saved.size() >= 20) {
                send(from, "info", "Kotak masuk " + to + " penuh.", "");
                return;
            }
            saved.add(from.getName() + "\t" + text);
            inbox.set(key, saved);
            saveInbox();
            send(from, "info", to + " offline, pesan disimpan.", "");
            from.sendMessage("[PM -> " + to + " (offline)] " + text);
            return;
        }
        lastPm.put(target.getUniqueId(), from.getName());
        send(target, "chat", from.getName(), from.getName() + ": " + text);
        from.sendMessage("[PM -> " + target.getName() + "] " + text);
        target.sendMessage("[PM dari " + from.getName() + "] " + text);
    }

    private void call(Player from, String to, String mode) {
        Player target = getServer().getPlayerExact(to);
        if (target == from || !hasMod(target)) {
            send(from, "info", to + " tidak bisa dihubungi.", "");
            return;
        }
        if (calls.containsKey(from.getUniqueId()) || calls.containsKey(target.getUniqueId())) {
            send(from, "info", "Nomor sedang sibuk.", "");
            return;
        }
        Call c = new Call();
        c.caller = from.getUniqueId();
        c.callee = target.getUniqueId();
        c.mode = mode;
        calls.put(c.caller, c);
        calls.put(c.callee, c);
        send(from, "ringing", target.getName(), mode);
        send(target, "incoming", from.getName(), mode);
    }

    private void accept(Player player) {
        Call c = calls.get(player.getUniqueId());
        if (c == null || c.active || !c.callee.equals(player.getUniqueId())) return;
        Player caller = getServer().getPlayer(c.caller);
        if (caller == null) return;
        c.active = true;
        send(caller, "connected", player.getName(), c.mode);
        send(player, "connected", caller.getName(), c.mode);
    }

    private void hangup(UUID who, String reason) {
        Call c = calls.get(who);
        if (c == null) return;
        calls.remove(c.caller);
        calls.remove(c.callee);
        send(getServer().getPlayer(who), "ended", "", reason);
        send(getServer().getPlayer(c.other(who)), "ended", "", reason);
    }

    private void relay(Player from, byte[] frame) {
        Call c = calls.get(from.getUniqueId());
        UUID partner = c != null && c.active ? c.other(from.getUniqueId()) : null;
        for (Player to : getServer().getOnlinePlayers()) {
            if (to == from || !to.getListeningPluginChannels().contains(AUDIO)) continue;
            float volume = 0;
            if (to.getUniqueId().equals(partner)) {
                volume = 1;
            } else if (to.getWorld().equals(from.getWorld())) {
                volume = (float) Math.max(0, 1 - to.getLocation().distance(from.getLocation()) / VOICE_RANGE);
            }
            if (volume <= 0) continue;
            float v = volume;
            to.sendPluginMessage(this, AUDIO, packet(out -> {
                out.writeLong(from.getUniqueId().getMostSignificantBits());
                out.writeLong(from.getUniqueId().getLeastSignificantBits());
                out.writeFloat(v);
                writeVarInt(out, frame.length);
                out.write(frame);
            }));
        }
    }

    private void saveInbox() {
        try {
            inbox.save(inboxFile);
        } catch (IOException e) {
            getLogger().warning("Gagal menyimpan pesan: " + e);
        }
    }

    // ---------- format paket ----------

    private interface Writer { void write(DataOutputStream out) throws IOException; }

    private static byte[] packet(Writer writer) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writer.write(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private void send(Player p, String type, String a, String b) {
        if (!hasMod(p)) return;
        p.sendPluginMessage(this, MSG, packet(out -> {
            writeString(out, type);
            writeString(out, a);
            writeString(out, b);
        }));
    }

    private static void writeString(DataOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, b.length);
        out.write(b);
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = readVarInt(in);
        if (length < 0 || length > 8192) throw new IOException("teks terlalu panjang");
        byte[] b = new byte[length];
        in.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            byte b = in.readByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
        }
        throw new IOException("varint rusak");
    }
}
