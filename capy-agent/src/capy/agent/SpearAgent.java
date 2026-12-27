package capy.agent;

import java.io.File;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Executor;

/**
 * Capy Launcher'in Spear tusu. Mod degildir, oyunun dosyalarini degistirmez.
 * Launcher tusa basildiginda tetik dosyasina bir bayt ekler; burada hotbar'daki Lunge'li
 * mizraga gecilir, vurulur ve eski slota donulur. Yalnizca 26.x (acik isimli) surumlerde calisir.
 */
public final class SpearAgent {
    private static final int POLL_MS = 15;
    private static final int RETURN_MS = 90;

    private static volatile boolean busy;

    public static void premain(String args, Instrumentation inst) {
        if (args == null || args.isEmpty()) return;
        File trigger = new File(args);
        Thread thread = new Thread(() -> watch(trigger, inst), "capy-spear");
        thread.setDaemon(true);
        thread.start();
    }

    private static void watch(File trigger, Instrumentation inst) {
        long seen = trigger.length();
        Class<?> minecraft = null;
        try {
            while (true) {
                Thread.sleep(POLL_MS);
                long now = trigger.length();
                if (now == seen) continue;
                seen = now;
                if (minecraft == null) minecraft = find(inst);
                if (minecraft == null || busy) continue;
                Object mc = minecraft.getMethod("getInstance").invoke(null);
                if (mc == null) continue;
                busy = true;
                ((Executor) mc).execute(() -> strike(mc));
            }
        } catch (Throwable t) {
            System.out.println("[Capy] Spear durdu: " + t);
        }
    }

    private static Class<?> find(Instrumentation inst) {
        for (Class<?> c : inst.getAllLoadedClasses()) {
            if (c.getName().equals("net.minecraft.client.Minecraft")) return c;
        }
        return null;
    }

    /** Oyun is parcaciginda calisir: mizraga gec ve ayni anda vur. */
    private static void strike(Object mc) {
        boolean scheduled = false;
        try {
            Object player = field(mc, "player");
            if (player == null || screenOpen(mc)) return;
            Object inventory = call(player, "getInventory");
            int found = findSpear(mc, inventory);
            if (found < 0) return;
            int original = (Integer) call(inventory, "getSelectedSlot");
            Method select = inventory.getClass().getMethod("setSelectedSlot", int.class);
            if (found != original) select.invoke(inventory, found);
            Method attack = mc.getClass().getDeclaredMethod("startAttack");
            attack.setAccessible(true);
            attack.invoke(mc);
            scheduled = true;
            later(() -> ((Executor) mc).execute(() -> {
                try {
                    select.invoke(inventory, original);
                } catch (Throwable t) {
                    System.out.println("[Capy] Spear donemedi: " + t);
                } finally {
                    busy = false;
                }
            }));
        } catch (Throwable t) {
            System.out.println("[Capy] Spear calismadi: " + t);
        } finally {
            if (!scheduled) busy = false;
        }
    }

    private static void later(Runnable action) {
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(RETURN_MS);
            } catch (InterruptedException e) {
                return;
            }
            action.run();
        }, "capy-spear-return");
        thread.setDaemon(true);
        thread.start();
    }

    private static int findSpear(Object mc, Object inventory) throws Exception {
        ClassLoader loader = mc.getClass().getClassLoader();
        Object enchantments = Class.forName("net.minecraft.core.component.DataComponents", true, loader)
                .getField("ENCHANTMENTS").get(null);
        Method getItem = inventory.getClass().getMethod("getItem", int.class);
        for (int i = 0; i < 9; i++) {
            Object stack = getItem.invoke(inventory, i);
            if ((Boolean) call(stack, "isEmpty")) continue;
            Object value = component(stack, enchantments);
            if (value == null) continue;
            for (Object holder : (Iterable<?>) call(value, "keySet")) {
                if ("minecraft:lunge".equals(call(holder, "getRegisteredName"))) return i;
            }
        }
        return -1;
    }

    private static Object component(Object stack, Object type) throws Exception {
        for (Method m : stack.getClass().getMethods()) {
            if (m.getName().equals("get") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(type)) {
                m.setAccessible(true);
                return m.invoke(stack, type);
            }
        }
        throw new NoSuchMethodException("ItemStack.get");
    }

    /** 26.1'de Minecraft.screen alani, 26.2 ve sonrasinda Minecraft.gui.screen() kullanilir. */
    private static boolean screenOpen(Object mc) throws Exception {
        try {
            Object gui = field(mc, "gui");
            return gui != null && call(gui, "screen") != null;
        } catch (NoSuchMethodException | NoSuchFieldException e) {
            return field(mc, "screen") != null;
        }
    }

    private static Object field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static Object call(Object owner, String name) throws Exception {
        Method m = owner.getClass().getMethod(name);
        m.setAccessible(true);
        return m.invoke(owner);
    }
}
