import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue;

class CheckVideoFeedDex {
    private static final String LEGACY = "Lcom/pinterest/legacy/feeds/Feed;";
    private static final String LIST = "Ljava/util/List;";
    private static final String EXTENSION = "Lapp/browzomje/extension/pinterest/";
    private static final String FILTER = EXTENSION + "VideoFeedFilter;->filter(" + LIST + ")" + LIST;
    private static final String VIDEO_UTILS = EXTENSION + "PinterestUtils;->";

    private record Grid(String dynamic, String response, String rawAppend,
                        String append, String replace, String insert) {}

    private record Download(String owner, String pinBuilder, String tracksBuilder, String menu, String actions,
                            String pin, String page, String pagePredicate, String format) {}

    public static void main(String[] args) throws Exception {
        String version = args.length > 2 ? args[2] : "14.39.0";
        Grid grid = switch (version) {
            case "14.39.0" -> new Grid("Ltu1/g0;", "Ltu1/k;", "Ltu1/p;", "A", "j0", "Y");
            case "14.43.0" -> new Grid("Lsw1/l0;", "Lsw1/m;", "Lsw1/r;", "z", "j0", "X");
            case "14.44.0" -> new Grid("Ldx1/o0;", "Ldx1/n;", "Ldx1/s;", "y", "g0", "U");
            case "14.45.0" -> new Grid("Lu12/i0;", "Lu12/k;", "Lu12/p;", "w", "g0", "U");
            case "14.47.0" -> new Grid("Lmqv;", "Lyvk;", "Ldwk;", "y", "g0", "T");
            case "14.46.0" -> new Grid("Ltbv;", "Lejk;", "Ljjk;", "y", "g0", "T");
            default -> throw new IllegalArgumentException("Unsupported test version " + version);
        };
        Download download = switch (version) {
            case "14.45.0" -> new Download("Lcd2/z;", "A", "w", "Lg61/w;", "Lo61/k;", "Lcom/pinterest/api/model/uu;",
                    "Lcom/pinterest/api/model/kl0;", "Lcom/pinterest/api/model/vl0;", "Lcom/pinterest/api/model/tv0;");
            case "14.47.0" -> new Download("Lapd;", "R", "K", "Lfdy;", "Lc6l;", "Lrxw;", "Lrrb0;", "Lhsb0;", "Ln5g0;");
            case "14.46.0" -> new Download("Lyyd0;", "i", "g", "Lmwx;", "Lqsk;", "Lihw;", "Lb2b0;", "Lt2b0;", "Lxef0;");
            default -> null;
        };
        Set<String> owners = new HashSet<>(List.of(LEGACY, grid.dynamic(), grid.response(), grid.rawAppend()));
        if (download != null) {
            owners.addAll(List.of(download.owner(), download.menu(), download.actions(), download.pin(),
                    download.pagePredicate(), download.format()));
        }
        var original = load(args[0], owners);
        var patched = load(args[1], owners);

        verifyFeed(original, patched, LEGACY, method -> signature(method, "V", LIST) ? 1 : -1, 1);
        verifyFeed(original, patched, grid.response(), method -> method.getName().equals("<init>")
                && signature(method, "V", "Ljava/lang/String;", LIST, "Z") ? 2 : -1, 1);
        verifyFeed(original, patched, grid.rawAppend(), method -> method.getName().equals("b")
                && signature(method, "V", LIST) ? 1 : -1, 1);
        verifyFeed(original, patched, grid.dynamic(), method -> {
            String name = method.getName();
            if ((name.equals(grid.append()) || name.equals(grid.replace())) && signature(method, "V", LIST, "Z")) return 1;
            return name.equals(grid.insert()) && signature(method, "V", "I", LIST) ? 2 : -1;
        }, 3);
        System.out.println("PASS legacy, GraphQL and dynamic-grid video filter inputs and native code");

        if (download != null) {
            verifyDownload(original, patched, download);
            System.out.println("PASS video Pin and format capture, menu receiver and native story model contracts");
        }
    }

    private static void verifyFeed(Map<String, ClassDef> original, Map<String, ClassDef> patched, String owner,
                                   ToIntFunction<Method> filterParam, int expected) {
        int hooks = 0;
        for (Method source : original.get(owner).getMethods()) {
            if (source.getImplementation() == null) continue;
            Method target = sameMethod(patched.get(owner), source);
            var before = code(source);
            var after = code(target);
            int param = filterParam.applyAsInt(source);
            verifyNativeCode(before, after.subList(param < 0 ? 0 : 2, after.size()), source);
            if (param < 0) continue;

            hooks++;
            int register = firstParameterRegister(target) + param;
            verifyRange(after.get(0), FILTER, register, 1, source);
            check(after.get(1).getOpcode() == Opcode.MOVE_RESULT_OBJECT
                    && ((OneRegisterInstruction) after.get(1)).getRegisterA() == register,
                    "filtered input replaces the correct list parameter in " + source);
        }
        check(hooks == expected, "expected " + expected + " feed hooks in " + owner + ", found " + hooks);
    }

    private static void verifyDownload(Map<String, ClassDef> original, Map<String, ClassDef> patched,
                                       Download download) {
        ClassDef video = original.get(download.owner());
        Method pin = uniqueMethod(video, method -> method.getName().equals(download.pinBuilder())
                && method.getParameterTypes().equals(List.of(download.pin(), "Ljava/lang/Integer;")));
        Method tracks = uniqueMethod(video, method -> method.getName().equals(download.tracksBuilder())
                && method.getParameterTypes().size() == 8
                && method.getParameterTypes().get(0).toString().equals("Ljava/lang/String;")
                && method.getParameterTypes().get(1).toString().equals("Ljava/util/Map;"));
        check(pin.getReturnType().equals(tracks.getReturnType()), "both video builders return the player model");
        verifyCapture(pin, sameMethod(patched.get(download.owner()), pin),
                "setCurrentVideoPin(Ljava/lang/Object;)V", 1);
        verifyCapture(tracks, sameMethod(patched.get(download.owner()), tracks),
                "setCurrentVideoTracks(Ljava/lang/String;Ljava/util/Map;)V", 2);

        ClassDef menu = original.get(download.menu());
        requirePublicField(menu, "j", "Ljava/lang/String;");
        requirePublicField(menu, "g", download.actions());
        ClassDef actions = original.get(download.actions());
        requirePublicField(actions, "l", "Z");
        requirePublicField(actions, "m", "Z");
        var actionDescription = code(uniqueMethod(actions, method -> method.getName().equals("toString")));
        for (String anchor : List.of("GridActionsViewParams(reason=", ", isVideo=", ", isStoryPin=")) {
            check(actionDescription.stream().anyMatch(instruction -> ref(instruction).equals(anchor)),
                    "native grid action marker " + anchor);
        }
        Method ctor = uniqueMethod(menu, method -> method.getName().equals("<init>")
                && method.getParameterTypes().size() >= 25);
        Method patchedCtor = sameMethod(patched.get(download.menu()), ctor);
        List<Instruction> menuCode = code(patchedCtor);
        String option = VIDEO_UTILS + "addDownloadVideoOption(Ljava/lang/Object;)V";
        int optionAt = findCall(menuCode, option, patchedCtor);
        int superAt = findCall(menuCode, menu.getSuperclass() + "-><init>(", patchedCtor);
        check(superAt < optionAt, "menu receiver is initialized before video options");
        verifyRange(menuCode.get(optionAt), option, firstParameterRegister(patchedCtor), 1, patchedCtor);

        Method nativePage = uniqueMethod(original.get(download.pagePredicate()), method -> method.getName().equals("c")
                && signature(method, "Z", download.page()));
        check(AccessFlags.PUBLIC.isSet(nativePage.getAccessFlags())
                && AccessFlags.STATIC.isSet(nativePage.getAccessFlags()), "native page predicate is callable");
        check(hasSerializedField(original.get(download.pin()), "story_pin_data"), "Pin has native story metadata");
        check(hasSerializedField(original.get(download.format()), "url"), "format has native URL metadata");
    }

    private static void verifyCapture(Method source, Method target, String hook, int count) {
        check(AccessFlags.STATIC.isSet(source.getAccessFlags()), "video builder is static: " + source);
        var after = code(target);
        check(findCall(after, VIDEO_UTILS + hook, target) == 0, "capture starts before native code in " + source);
        verifyRange(after.get(0), VIDEO_UTILS + hook, firstParameterRegister(target), count, target);
        verifyNativeCode(code(source), after.subList(1, after.size()), source);
    }

    // Includes the receiver and counts wide parameters by their register width.
    private static int firstParameterRegister(Method method) {
        int width = AccessFlags.STATIC.isSet(method.getAccessFlags()) ? 0 : 1;
        for (CharSequence type : method.getParameterTypes()) {
            width += type.charAt(0) == 'J' || type.charAt(0) == 'D' ? 2 : 1;
        }
        return method.getImplementation().getRegisterCount() - width;
    }

    private static void verifyRange(Instruction call, String target, int register, int count, Method method) {
        check(call.getOpcode() == Opcode.INVOKE_STATIC_RANGE && ref(call).equals(target),
                "expected invoke-static/range of " + target + " in " + method);
        var range = (RegisterRangeInstruction) call;
        check(range.getStartRegister() == register && range.getRegisterCount() == count,
                "wrong argument registers for " + target + " in " + method);
    }

    private static void verifyNativeCode(List<Instruction> before, List<Instruction> after, Method source) {
        check(before.size() == after.size(), "original instruction count changed in " + source);
        for (int i = 0; i < before.size(); i++) {
            Instruction a = before.get(i);
            Instruction b = after.get(i);
            check(a.getOpcode() == b.getOpcode() && ref(a).equals(ref(b)), "native instruction changed in " + source);
            if (a instanceof OffsetInstruction branch) {
                check(branch.getCodeOffset() == ((OffsetInstruction) b).getCodeOffset(), "native branch changed in " + source);
            }
        }
    }

    private static void requirePublicField(ClassDef owner, String name, String type) {
        for (var field : owner.getFields()) {
            if (field.getName().equals(name) && field.getType().equals(type)
                    && AccessFlags.PUBLIC.isSet(field.getAccessFlags())) return;
        }
        throw new AssertionError("Expected accessible " + name + ":" + type + " in " + owner.getType());
    }

    private static boolean hasSerializedField(ClassDef owner, String name) {
        for (var field : owner.getFields()) {
            for (var annotation : field.getAnnotations()) {
                for (var value : annotation.getElements()) {
                    if (value.getName().equals("value") && value.getValue() instanceof StringEncodedValue string
                            && string.getValue().equals(name)) return true;
                }
            }
        }
        return false;
    }

    private static int findCall(List<Instruction> code, String target, Method method) {
        int found = -1;
        for (int i = 0; i < code.size(); i++) {
            if (!ref(code.get(i)).startsWith(target)) continue;
            check(found < 0, "duplicate call to " + target + " in " + method);
            found = i;
        }
        check(found >= 0, "missing call to " + target + " in " + method);
        return found;
    }

    private static boolean signature(Method method, String returns, String... params) {
        return method.getReturnType().equals(returns) && method.getParameterTypes().equals(List.of(params));
    }

    private static Method sameMethod(ClassDef patched, Method source) {
        return uniqueMethod(patched, method -> method.toString().equals(source.toString()));
    }

    private static Method uniqueMethod(ClassDef owner, Predicate<Method> matches) {
        Method found = null;
        for (Method method : owner.getMethods()) {
            if (!matches.test(method)) continue;
            check(found == null, "ambiguous method in " + owner.getType());
            found = method;
        }
        check(found != null, "expected method missing in " + owner.getType());
        return found;
    }

    private static Map<String, ClassDef> load(String path, Set<String> owners) throws Exception {
        var apk = DexFileFactory.loadDexContainer(new File(path), Opcodes.getDefault());
        Map<String, ClassDef> classes = new HashMap<>();
        for (String entry : apk.getDexEntryNames()) {
            for (ClassDef type : apk.getEntry(entry).getDexFile().getClasses()) {
                if (owners.contains(type.getType())) classes.put(type.getType(), type);
            }
            if (classes.size() == owners.size()) return classes;
        }
        var missing = new HashSet<>(owners);
        missing.removeAll(classes.keySet());
        throw new AssertionError("Missing DEX classes " + missing);
    }

    private static List<Instruction> code(Method method) {
        var instructions = new ArrayList<Instruction>();
        method.getImplementation().getInstructions().forEach(instructions::add);
        return instructions;
    }

    private static String ref(Instruction instruction) {
        return instruction instanceof ReferenceInstruction reference ? reference.getReference().toString() : "";
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
}
