package me.factions;

import java.io.File;
import java.io.IOException;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class SimpleFactions extends JavaPlugin {
    final Map<String, Faction> factions = new LinkedHashMap<>(); // lowercase name
    final Map<String, Faction> claims = new HashMap<>();         // chunk key

    @Override
    public void onEnable() {
        saveDefaultConfig();
        load();
        getServer().getPluginManager().registerEvents(new Protection(this), this);
    }

    static String key(Chunk c) {
        return c.getWorld().getName() + "," + c.getX() + "," + c.getZ();
    }

    Faction of(UUID id) {
        for (Faction f : factions.values()) if (f.ranks.containsKey(id)) return f;
        return null;
    }

    Faction named(String name) {
        return factions.get(name.toLowerCase(Locale.ROOT));
    }

    int power(Faction f) {
        return f.ranks.size() * getConfig().getInt("power-per-member", 20);
    }

    private static void msg(CommandSender s, String text) {
        s.sendMessage(ChatColor.YELLOW + text);
    }

    private static String nameOf(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? "unknown" : n;
    }

    private static UUID member(Faction f, String name) {
        for (UUID id : f.ranks.keySet()) if (nameOf(id).equalsIgnoreCase(name)) return id;
        return null;
    }

    private void broadcast(Faction f, String text) {
        for (UUID id : f.ranks.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) msg(p, text);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            msg(sender, "Players only.");
            return true;
        }
        Player p = (Player) sender;
        UUID id = p.getUniqueId();
        Faction f = of(id);
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "help";
        String arg = args.length > 1 ? args[1] : null;
        if (cmd.getName().equals("promote") || cmd.getName().equals("demote")) {
            sub = cmd.getName();
            arg = args.length > 0 ? args[0] : null;
        }

        switch (sub) {
            case "create": create(p, f, arg); break;
            case "join": join(p, f, arg); break;
            case "list":
                msg(p, "Factions (" + factions.size() + "):");
                for (Faction x : factions.values())
                    msg(p, "- " + x.name + " (" + x.ranks.size() + " members, " + x.claims.size() + " chunks)");
                break;
            case "info": info(p, arg == null ? f : named(arg)); break;
            case "disband": case "invite": case "uninvite": case "leave": case "kick":
            case "promote": case "demote": case "leader": case "claim": case "unclaim":
            case "owner": case "access": case "open": case "close":
            case "home": case "sethome": case "delhome":
                if (f == null) msg(p, "You're not in a faction.");
                else manage(p, f, sub, arg);
                break;
            default:
                msg(p, "/f create <name>, disband, invite <player>, uninvite <player>");
                msg(p, "/f join <faction>, leave, kick <player>, info [faction], list");
                msg(p, "/promote <player>, /demote <player>, /f leader <player>");
                msg(p, "/f owner <player|none>, /f access <rank> (this chunk)");
                msg(p, "/f open, /f close (member building on this chunk)");
                msg(p, "/f home, sethome, delhome");
                msg(p, "/f claim [radius], unclaim [radius]");
        }
        return true;
    }

    private void create(Player p, Faction current, String name) {
        int max = getConfig().getInt("max-name-length", 16);
        if (current != null) msg(p, "Leave your current faction first.");
        else if (name == null) msg(p, "Usage: /f create <name>");
        else if (!name.matches("[A-Za-z0-9_]+") || name.length() > max)
            msg(p, "Use letters, numbers or _ (max " + max + ").");
        else if (named(name) != null) msg(p, "That name is taken.");
        else {
            factions.put(name.toLowerCase(Locale.ROOT), new Faction(name));
            named(name).ranks.put(p.getUniqueId(), Rank.OWNER);
            save();
            msg(p, "Created faction " + name + ".");
        }
    }

    private void join(Player p, Faction current, String name) {
        Faction f = name == null ? null : named(name);
        if (current != null) msg(p, "Leave your current faction first.");
        else if (f == null) msg(p, "No such faction. Usage: /f join <faction>");
        else if (!f.invites.remove(p.getUniqueId())) msg(p, "You haven't been invited.");
        else {
            f.ranks.put(p.getUniqueId(), Rank.MEMBER);
            save();
            broadcast(f, p.getName() + " joined the faction.");
        }
    }

    private void info(Player p, Faction f) {
        if (f == null) {
            msg(p, "No such faction. Usage: /f info <faction>");
            return;
        }
        msg(p, "--- " + f.name + " ---");
                StringBuilder names = new StringBuilder();
        for (UUID m : f.ranks.keySet())
            names.append(nameOf(m)).append(" (").append(f.rank(m).label()).append(")  ");
        msg(p, "Members: " + names);
        msg(p, "Land: " + f.claims.size() + " / " + power(f) + " power");
    }

    private static Rank needed(String sub) {
        switch (sub) {
            case "leave": case "home": return Rank.MEMBER;
            case "invite": case "uninvite": case "kick": return Rank.MOD;
            case "disband": case "leader": return Rank.OWNER;
            default: return Rank.COOWNER; // claim, promote, sethome and the rest
        }
    }

    private void manage(Player p, Faction f, String sub, String arg) {
        UUID id = p.getUniqueId();
        Rank mine = f.rank(id);
        if (!mine.atLeast(needed(sub))) {
            msg(p, "You need to be " + needed(sub).label() + " or higher.");
            return;
        }
        if (sub.equals("claim") || sub.equals("unclaim")) {
            claim(p, f, arg, sub.equals("claim"));
            return;
        }
        if (sub.equals("home") || sub.equals("sethome") || sub.equals("delhome")) {
            home(p, f, sub);
            return;
        }
        if (sub.equals("leave")) {
            if (mine == Rank.OWNER) {
                msg(p, "Use /f leader <player> or /f disband first.");
                return;
            }
            f.remove(id);
            save();
            msg(p, "You left " + f.name + ".");
            broadcast(f, p.getName() + " left the faction.");
            return;
        }
        if (sub.equals("disband")) {
            broadcast(f, f.name + " was disbanded.");
            claims.values().removeIf(x -> x == f);
            factions.remove(f.name.toLowerCase(Locale.ROOT));
            save();
            return;
        }
        if (sub.equals("open") || sub.equals("close")) {
            plot(p, f, sub, "");
            return;
        }
        if (arg == null) {
            msg(p, "Add a name or rank after " + sub + ".");
            return;
        }
        if (sub.equals("owner") || sub.equals("access")) {
            plot(p, f, sub, arg);
            return;
        }
        if (sub.equals("invite") || sub.equals("uninvite")) {
            Player target = Bukkit.getPlayerExact(arg);
            if (target == null) msg(p, "That player isn't online.");
            else if (sub.equals("uninvite")) {
                f.invites.remove(target.getUniqueId());
                msg(p, "Invite cancelled.");
            } else if (f.ranks.containsKey(target.getUniqueId())) msg(p, "Already a member.");
            else {
                f.invites.add(target.getUniqueId());
                msg(p, "Invited " + target.getName() + ".");
                msg(target, "You've been invited. Type /f join " + f.name);
            }
            return;
        }
        UUID t = member(f, arg);
        if (t == null || t.equals(id)) {
            msg(p, "Pick another member of your faction.");
            return;
        }
        Rank theirs = f.rank(t);
        if (sub.equals("leader")) {
            f.ranks.put(id, Rank.COOWNER);
            f.ranks.put(t, Rank.OWNER);
        } else if (theirs.atLeast(mine)) {
            msg(p, "You can only do that to lower ranks.");
            return;
        } else if (sub.equals("kick")) f.remove(t);
        else if (sub.equals("demote")) {
            if (theirs == Rank.MEMBER) {
                msg(p, "They're already the lowest rank.");
                return;
            }
            f.ranks.put(t, Rank.values()[theirs.ordinal() - 1]);
        } else {
            Rank next = Rank.values()[theirs.ordinal() + 1];
            if (next.atLeast(mine)) {
                msg(p, "You can't promote them that high. Owners use /f leader.");
                return;
            }
            f.ranks.put(t, next);
        }
        save();
        broadcast(f, p.getName() + " used " + sub + " on " + nameOf(t) + ".");
    }

    private void home(Player p, Faction f, String sub) {
        if (sub.equals("sethome")) {
            if (claims.get(key(p.getLocation().getChunk())) != f) {
                msg(p, "Set the home inside your faction's land.");
                return;
            }
            f.home = p.getLocation();
            save();
            broadcast(f, p.getName() + " set the faction home.");
        } else if (f.home == null) {
            msg(p, "Your faction has no home set.");
        } else if (sub.equals("delhome")) {
            f.home = null;
            save();
            broadcast(f, p.getName() + " removed the faction home.");
        } else if (claims.get(key(f.home.getChunk())) != f) {
            msg(p, "The home is no longer in your land. Set a new one.");
        } else {
            p.teleport(f.home);
            msg(p, "Teleported to the faction home.");
        }
    }

    private void plot(Player p, Faction f, String sub, String arg) {
        String k = key(p.getLocation().getChunk());
        if (claims.get(k) != f) {
            msg(p, "Stand in one of your faction's claims.");
            return;
        }
        if (sub.equals("open")) {
            f.open.add(k);
            msg(p, "Members can now build in this chunk.");
        } else if (sub.equals("close")) {
            f.open.remove(k);
            msg(p, "Only veterans and higher can build in this chunk.");
        } else if (sub.equals("access")) {
            Rank r = Rank.parse(arg);
            if (r == null) {
                msg(p, "Ranks: member, veteran, mod, coowner, owner");
                return;
            }
            f.access.put(k, r);
            msg(p, "Chests here now need " + r.label() + " or higher.");
        } else if (arg.equalsIgnoreCase("none")) {
            f.plotOwners.remove(k);
            msg(p, "This claim has no personal owner now.");
        } else {
            UUID t = member(f, arg);
            if (t == null) {
                msg(p, "That player isn't in your faction.");
                return;
            }
            f.plotOwners.put(k, t);
            msg(p, "This claim now belongs to " + nameOf(t) + ".");
        }
        save();
    }

    Rank chestRank(Faction f, String k) {
        Rank r = f.access.get(k);
        if (r != null) return r;
        Rank d = Rank.parse(getConfig().getString("default-chest-rank", "mod"));
        return d == null ? Rank.MOD : d;
    }

    private void claim(Player p, Faction f, String arg, boolean claiming) {
        int radius = 1;
        try {
            if (arg != null) radius = Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            radius = 0;
        }
        int max = getConfig().getInt("max-claim-radius", 10);
        if (radius < 1 || radius > max) {
            msg(p, "Radius must be 1 to " + max + ".");
            return;
        }
        String world = p.getWorld().getName();
        if (claiming && getConfig().getStringList("no-claim-worlds").contains(world)) {
            msg(p, "You can't claim in this world.");
            return;
        }
        Chunk here = p.getLocation().getChunk();
        int done = 0, taken = 0, noPower = 0;
        // ring by ring, so the closest chunks are claimed first
        for (int ring = 0; ring < radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    String k = world + "," + (here.getX() + dx) + "," + (here.getZ() + dz);
                    Faction owner = claims.get(k);
                    if (!claiming) {
                        if (owner != f) continue;
                        claims.remove(k);
                        f.claims.remove(k);
                        f.plotOwners.remove(k);
                        f.access.remove(k);
                        f.open.remove(k);
                        done++;
                    } else if (owner != null) {
                        if (owner != f) taken++;
                    } else if (f.claims.size() >= power(f)) {
                        noPower++;
                    } else {
                        claims.put(k, f);
                        f.claims.add(k);
                        done++;
                    }
                }
            }
        }
        if (done > 0) save();
        msg(p, (claiming ? "Claimed " : "Unclaimed ") + done + " chunk(s). Land: "
                + f.claims.size() + " / " + power(f));
        if (taken > 0) msg(p, taken + " skipped: owned by another faction.");
        if (noPower > 0) msg(p, noPower + " skipped: not enough power.");
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Faction f : factions.values()) {
            ConfigurationSection s = y.createSection(f.name);
            for (Map.Entry<UUID, Rank> e : f.ranks.entrySet())
                s.set("ranks." + e.getKey(), e.getValue().name());
            s.set("claims", new ArrayList<>(f.claims));
            // lists, because world names may contain dots
            List<String> owners = new ArrayList<>(), access = new ArrayList<>();
            f.plotOwners.forEach((k, v) -> owners.add(k + ";" + v));
            f.access.forEach((k, v) -> access.add(k + ";" + v.name()));
            s.set("plot-owners", owners);
            s.set("access", access);
            s.set("open", new ArrayList<>(f.open));
            s.set("home", f.home);
        }
        try {
            y.save(new File(getDataFolder(), "data.yml"));
        } catch (IOException e) {
            getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "data.yml"));
        for (String name : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(name);
            Faction f = new Faction(name);
            ConfigurationSection r = s.getConfigurationSection("ranks");
            if (r == null) continue;
            for (String m : r.getKeys(false))
                f.ranks.put(UUID.fromString(m), Rank.valueOf(r.getString(m)));
            for (String c : s.getStringList("claims")) {
                f.claims.add(c);
                claims.put(c, f);
            }
            for (String line : s.getStringList("plot-owners")) {
                String[] a = line.split(";");
                f.plotOwners.put(a[0], UUID.fromString(a[1]));
            }
            for (String line : s.getStringList("access")) {
                String[] a = line.split(";");
                f.access.put(a[0], Rank.valueOf(a[1]));
            }
            f.open.addAll(s.getStringList("open"));
            f.home = (org.bukkit.Location) s.get("home");
            factions.put(name.toLowerCase(Locale.ROOT), f);
        }
    }
}
