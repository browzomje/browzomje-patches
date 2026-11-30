package app.browzomje.extension.pinterest;

import java.lang.reflect.*;
import java.util.*;

/** Resolve the board bound to a menu, never a cover Pin or a previous feed. */
public final class BoardSelection {
    private static final ThreadLocal<String> BOUND=new ThreadLocal<>();
    private BoardSelection() {}
    public static void bind(Object model) {
        BOUND.remove();
        if(isBoard(model)) {
            Object id=AdDetector.fieldValueBySerializedName(model,"id");
            if(id instanceof String && ((String)id).matches("[0-9]+"))BOUND.set((String)id);
        }
    }
    static String take() {String value=BOUND.get();BOUND.remove();return value;}

    static boolean isBoard(Object model) {
        return AdDetector.hasSerializedField(model,"pin_count")
                && AdDetector.fieldValueBySerializedName(model,"name") instanceof String;
    }
    static String id(Object root) {
        Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        Set<String> found=new HashSet<>();
        int foundDepth=Integer.MAX_VALUE;
        ArrayDeque<Object[]> queue=new ArrayDeque<>();if(root!=null)queue.add(new Object[]{root,0});
        while(!queue.isEmpty() && seen.size()<2000) {
            Object[] work=queue.remove();Object value=work[0];int depth=(Integer)work[1];
            if(depth>foundDepth)break;
            if(value==null || !seen.add(value))continue;
            if(isBoard(value)) {
                Object id=AdDetector.fieldValueBySerializedName(value,"id");
                if(id instanceof String && ((String)id).matches("[0-9]+")){found.add((String)id);foundDepth=depth;}
                continue;
            }
            if(depth>=7)continue;
            if(value instanceof Iterable) {for(Object item:(Iterable<?>)value)if(item!=null)queue.add(new Object[]{item,depth+1});continue;}
            String name=value.getClass().getName();
            if(name.startsWith("android.")||name.startsWith("java.")||name.startsWith("kotlin.")||name.startsWith("androidx."))continue;
            for(Class<?> c=value.getClass();c!=null&&c!=Object.class;c=c.getSuperclass())for(Field f:c.getDeclaredFields()) {
                if(Modifier.isStatic(f.getModifiers())||f.getType().isPrimitive())continue;
                try{f.setAccessible(true);Object item=f.get(value);if(item!=null)queue.add(new Object[]{item,depth+1});}catch(ReflectiveOperationException|RuntimeException unavailable){}
            }
        }
        MorpheLog.i(MorpheLog.BOARD_MENU,"board menu identity: " + found.size() + " nearest matches across " + seen.size() + " objects; handler=" + (root==null?"none":root.getClass().getName()));
        return found.size()==1?found.iterator().next():null;
    }
}
