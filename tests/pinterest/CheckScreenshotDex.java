import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.SwitchPayload;
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;

class CheckScreenshotDex {
    private static final String UTIL = "Lapp/browzomje/extension/pinterest/PinterestUtils;->";
    private static final String ACTIVITY = "Landroidx/fragment/app/FragmentActivity;";

    public static void main(String[] args) throws Exception {
        List<String> methods = switch (args[2]) {
            case "14.39.0" -> List.of("Lst/l;->C9(Lst/l;Lcom/pinterest/api/model/oe;)V",
                    "Ljb1/c;->i(Lu93/f0;Lpx2/f;Lob0/y;)V", "Ldr2/o;->b(Ldr2/j;" + ACTIVITY + ")V");
            case "14.43.0" -> List.of("Lvt/l;->K9(Lvt/l;Lcom/pinterest/api/model/pe;)V",
                    "Lwc1/b;->e(Leb3/g0;Lcz2/g;Ljc0/y;)V", "Lrs2/m;->b(Lrs2/h;" + ACTIVITY + ")V");
            case "14.44.0" -> List.of("Lfu/n;->S9(Lfu/n;Lcom/pinterest/api/model/pe;)V",
                    "Lid1/c;->i(Lbc3/i0;Lwz2/g;Lvc0/z;)V", "Lht2/m;->a(Lht2/i;" + ACTIVITY + ")V");
            case "14.45.0" -> List.of("Lfu/m;->Y9(Lfu/m;Lcom/pinterest/api/model/uu;)V",
                    "Lag1/k;->h(Ljj3/h0;Lv63/h;Lgd0/a0;)V", "Lyz2/l;->a(Lyz2/h;" + ACTIVITY + ")V");
            case "14.47.0" -> List.of("Ljqy;->ja(Lrxw;)V", "Lltu;->e(Ll7c;Lbj90;Lbhg;)V",
                    "Lpd60;->a(Lld60;" + ACTIVITY + ")V");
            case "14.46.0" -> List.of("Lo9y;->fa(Lihw;)V", "Lzeu;->e(Lr2c;Lhx80;Lw9g;)V",
                    "Ljt50;->a(Lft50;" + ACTIVITY + ")V");
            default -> throw new IllegalArgumentException("Unsupported Pinterest version " + args[2]);
        };
        var before = load(args[0], methods);
        var after = load(args[1], methods);
        Method legacy = after.get(methods.get(0));
        verify(before.get(methods.get(0)), legacy, "has_api", "blockLegacyScreenshotFlow(Ljava/lang/Object;)Z",
                firstInput(legacy));
        Method sba = after.get(methods.get(1));
        verify(before.get(methods.get(1)), sba, "sg_android_closeup_screenshot_api_14",
                "blockScreenshotEffect(Ljava/lang/Object;)Z", firstInput(sba) + receiverWidth(sba) + 1);
        verify(before.get(methods.get(2)), after.get(methods.get(2)), "sg_android_new_screenshot_api_14",
                "blockScreenshotObserver()Z", -1);
        System.out.println("PASS legacy, SBA and generic screenshot gates and preserved native paths");
    }

    private static void verify(Method before, Method after, String anchor, String gate, int argumentRegister) {
        var nativeCode = code(before);
        var patchedCode = code(after);
        check(nativeCode.stream().anyMatch(instruction -> ref(instruction).equals(anchor)), "native anchor in " + before);
        check(after.getImplementation().getRegisterCount() == before.getImplementation().getRegisterCount()
                && firstInput(after) > 0, "gate uses an existing local register in " + before);
        check(patchedCode.size() == nativeCode.size() + 5, "expected one screenshot gate in " + before);
        Instruction call = patchedCode.get(0);
        check(ref(call).equals(UTIL + gate), "exact gate call in " + before);
        if (argumentRegister < 0) {
            check(call.getOpcode() == Opcode.INVOKE_STATIC && ((FiveRegisterInstruction) call).getRegisterCount() == 0,
                    "generic observer gate has no inputs in " + before);
        } else {
            check(call.getOpcode() == Opcode.INVOKE_STATIC_RANGE, "object gate uses an argument range in " + before);
            var range = (RegisterRangeInstruction) call;
            check(range.getRegisterCount() == 1 && range.getStartRegister() == argumentRegister,
                    "gate must receive the selected fragment or SBA effect in " + before);
        }
        Instruction result = patchedCode.get(1);
        Instruction branch = patchedCode.get(2);
        Instruction earlyReturn = patchedCode.get(3);
        check(result.getOpcode() == Opcode.MOVE_RESULT && ((OneRegisterInstruction) result).getRegisterA() == 0,
                "boolean gate result saved in a local in " + before);
        check(branch.getOpcode() == Opcode.IF_EQZ && ((OneRegisterInstruction) branch).getRegisterA() == 0
                && earlyReturn.getOpcode() == Opcode.RETURN_VOID && patchedCode.get(4).getOpcode() == Opcode.NOP
                && ((OffsetInstruction) branch).getCodeOffset() == branch.getCodeUnits() + earlyReturn.getCodeUnits(),
                "disabled gate branches to the untouched native path in " + before);
        for (int i = 0; i < nativeCode.size(); i++) {
            Instruction a = nativeCode.get(i);
            Instruction b = patchedCode.get(i + 5);
            check(a.getOpcode() == b.getOpcode() && ref(a).equals(ref(b)) && operands(a).equals(operands(b)),
                    "native instruction and operands preserved at " + i + " in " + before);
        }
    }

    private static List<Number> operands(Instruction instruction) {
        var values = new ArrayList<Number>();
        if (instruction instanceof OffsetInstruction offset) values.add(offset.getCodeOffset());
        if (instruction instanceof WideLiteralInstruction literal) values.add(literal.getWideLiteral());
        if (instruction instanceof SwitchPayload payload) {
            for (var choice : payload.getSwitchElements()) {
                values.add(choice.getKey());
                values.add(choice.getOffset());
            }
        }
        if (instruction instanceof OneRegisterInstruction one) values.add(one.getRegisterA());
        if (instruction instanceof TwoRegisterInstruction two) values.add(two.getRegisterB());
        if (instruction instanceof ThreeRegisterInstruction three) values.add(three.getRegisterC());
        if (instruction instanceof RegisterRangeInstruction range) {
            values.add(range.getStartRegister());
            values.add(range.getRegisterCount());
        }
        if (instruction instanceof FiveRegisterInstruction five) {
            values.addAll(List.of(five.getRegisterCount(), five.getRegisterC(), five.getRegisterD(),
                    five.getRegisterE(), five.getRegisterF(), five.getRegisterG()).subList(0, 1 + five.getRegisterCount()));
        }
        return values;
    }

    private static int firstInput(Method method) {
        int width = receiverWidth(method);
        for (CharSequence type : method.getParameterTypes()) {
            width += type.charAt(0) == 'J' || type.charAt(0) == 'D' ? 2 : 1;
        }
        return method.getImplementation().getRegisterCount() - width;
    }

    private static int receiverWidth(Method method) {
        return AccessFlags.STATIC.isSet(method.getAccessFlags()) ? 0 : 1;
    }

    private static Map<String, Method> load(String path, List<String> descriptors) throws Exception {
        var apk = DexFileFactory.loadDexContainer(new File(path), Opcodes.getDefault());
        var owners = new HashSet<String>();
        for (String descriptor : descriptors) owners.add(descriptor.substring(0, descriptor.indexOf("->")));
        var methods = new HashMap<String, Method>();
        for (String entry : apk.getDexEntryNames()) {
            for (var type : apk.getEntry(entry).getDexFile().getClasses()) {
                if (!owners.contains(type.getType())) continue;
                for (Method method : type.getMethods()) {
                    String descriptor = method.toString();
                    if (descriptors.contains(descriptor)) methods.put(descriptor, method);
                }
            }
            if (methods.size() == descriptors.size()) return methods;
        }
        var missing = new HashSet<>(descriptors);
        missing.removeAll(methods.keySet());
        throw new AssertionError("Missing native screenshot methods " + missing);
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
