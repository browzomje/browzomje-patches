import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.SwitchPayload;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;

/** Verify the optional Create and Messages navigation patches when applied together. */
class CheckBottomBarDex extends CheckRegressionDex {
    private static final String UTILS = EXT + "PinterestUtils;";
    private static final String ADD_VIEW = "Landroid/view/ViewGroup;->addView(Landroid/view/View;)V";

    public static void main(String[] args) throws Exception {
        var original = read(args[0]);
        var patched = read(args[1]);
        checkTabs(original, patched);
        checkHeader(original, patched);
        System.out.println("PASS "+args[2]+": native bottom bar Create, Messages target, and Home header attachments");
    }

    private static void checkTabs(Map<String, ClassDef> original, Map<String, ClassDef> patched) {
        var builder = byStrings(original, "Ljava/util/ArrayList;", "[]",
                Set.of("hfp_global_nav_greeting_header_android", "android_search_fos2"));
        var old = code(builder);
        var changed = method(patched, builder.getDefiningClass(), builder.getName(), "[]");
        var updated = code(changed);
        int createFactory = tabFactory(original, builder, "nav_bar_tab_label_create");
        int inboxFactory = tabFactory(original, builder, "nav_bar_tab_label_inbox");
        int createDecision = createFactory - 1;
        int inboxDecision = createFactory + 3;
        check(old.get(createDecision).getOpcode() == Opcode.IF_EQZ
                && old.get(inboxDecision).getOpcode() == Opcode.IF_EQZ, "both branches are native tab gates");
        check(updated.get(createDecision).getOpcode() == Opcode.NOP, "Create tab gate removed");
        check(updated.get(inboxDecision).getOpcode() == Opcode.GOTO_16
                && targetIndex(updated, addresses(updated), inboxDecision) == inboxFactory,
                "Messages branches to the original Inbox tab factory");
        compareNative(builder, changed, 0, Set.of(createDecision, inboxDecision));

        var inboxFlag = code(method(patched, UTILS, "isInboxInBottomBar", "[]"));
        check(inboxFlag.size() >= 2 && inboxFlag.get(0).getOpcode() == Opcode.CONST_4
                && inboxFlag.get(0) instanceof NarrowLiteralInstruction literal && literal.getNarrowLiteral() == 1
                && inboxFlag.get(1).getOpcode() == Opcode.RETURN
                && ((OneRegisterInstruction) inboxFlag.get(0)).getRegisterA()
                == ((OneRegisterInstruction) inboxFlag.get(1)).getRegisterA(),
                "Messages signals the header to hide its Inbox shortcut");
    }

    private static int tabFactory(Map<String, ClassDef> original, Method builder, String label) {
        var matches = new ArrayList<Integer>();
        var instructions = code(builder);
        for (int i = 0; i < instructions.size(); i++) {
            var instruction = instructions.get(i);
            if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL || !(instruction instanceof ReferenceInstruction ref)
                    || !(ref.getReference() instanceof MethodReference reference)
                    || !reference.getDefiningClass().equals(builder.getDefiningClass())
                    || !reference.getParameterTypes().isEmpty()) continue;
            var factory = method(original, reference.getDefiningClass(), reference.getName(), "[]");
            if (code(factory).stream().anyMatch(candidate -> fieldName(candidate).equals(label))) matches.add(i);
        }
        check(matches.size() == 1, "unique original tab factory for "+label);
        return matches.get(0);
    }

    private static void checkHeader(Map<String, ClassDef> original, Map<String, ClassDef> patched) {
        String parameters = "[Landroid/view/View;, Landroid/os/Bundle;]";
        var header = byStrings(original, "V", parameters, Set.of("HOME_FEED_VIEW_PAGER_CURRENT_POSITION"));
        var originalCode = code(header);
        int inboxId = fieldIndex(originalCode, "home_feed_greeting_header_newshub_icon");
        check(originalCode.get(inboxId) instanceof OneRegisterInstruction resource
                && ref(originalCode.get(inboxId + 1)).endsWith("->setId(I)V")
                && originalCode.get(inboxId + 1) instanceof FiveRegisterInstruction assign
                && assign.getRegisterD() == resource.getRegisterA(),
                "native Inbox resource labels the View used by the attachment");
        int inboxRegister = ((FiveRegisterInstruction) originalCode.get(inboxId + 1)).getRegisterC();
        var attachments = new ArrayList<Integer>();
        for (int i = inboxId + 2; i + 1 < originalCode.size(); i++) {
            var first = originalCode.get(i);
            var next = originalCode.get(i + 1);
            if (ref(first).equals(ADD_VIEW) && ref(next).equals(ADD_VIEW)
                    && first instanceof FiveRegisterInstruction create && next instanceof FiveRegisterInstruction inbox
                    && create.getRegisterC() == inbox.getRegisterC()
                    && inbox.getRegisterD() == inboxRegister && create.getRegisterD() != inboxRegister) {
                attachments.add(i);
            }
        }
        check(attachments.size() == 1, "native Home header attaches Create and Inbox to the same container");
        int attachCreate = attachments.get(0);
        var updated = method(patched, header.getDefiningClass(), header.getName(), parameters);
        var updatedCode = code(updated);
        int view = header.getImplementation().getRegisterCount() - 2;
        check(updatedCode.get(0).getOpcode() == Opcode.MOVE_OBJECT_FROM16
                && updatedCode.get(0) instanceof TwoRegisterInstruction move && move.getRegisterB() == view
                && ref(updatedCode.get(1)).equals(UTILS+"->hideGreetingHeaderButtons(Landroid/view/View;)V"),
                "Home header visibility still receives the native View at entry");
        check(updatedCode.get(attachCreate + 2).getOpcode() == Opcode.NOP
                && shape(updatedCode.get(attachCreate + 3)).equals(shape(originalCode.get(attachCreate + 1))),
                "Home header bypasses Create and retains native Inbox attachment");
        compareNative(header, updated, 2, Set.of(attachCreate));
    }

    private static int fieldIndex(List<Instruction> instructions, String name) {
        var matches = new ArrayList<Integer>();
        for (int i = 0; i < instructions.size(); i++) {
            if (fieldName(instructions.get(i)).equals(name)) matches.add(i);
        }
        check(matches.size() == 1, "unique native Home header resource "+name);
        return matches.get(0);
    }

    private static String fieldName(Instruction instruction) {
        return instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof FieldReference field
                ? field.getName() : "";
    }

    private static Method byStrings(Map<String, ClassDef> types, String result, String parameters, Set<String> anchors) {
        var matches = new ArrayList<Method>();
        for (var owner : types.values()) {
            for (var method : owner.getMethods()) {
                if (!method.getReturnType().equals(result) || !method.getParameterTypes().toString().equals(parameters)
                        || method.getImplementation() == null) continue;
                var remaining = new HashSet<>(anchors);
                for (var instruction : method.getImplementation().getInstructions()) {
                    if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof StringReference string) {
                        remaining.remove(string.getString());
                    }
                }
                if (remaining.isEmpty()) matches.add(method);
            }
        }
        check(matches.size() == 1, "unique native method for "+anchors);
        return matches.get(0);
    }

    private static void compareNative(Method original, Method patched, int prefix, Set<Integer> replaced) {
        var before = code(original);
        var after = code(patched);
        check(original.getImplementation().getRegisterCount() == patched.getImplementation().getRegisterCount(),
                "native register frame retained");
        check(after.size() == before.size() + prefix, "only the expected native instructions changed");
        int[] oldAddresses = addresses(before);
        int[] newAddresses = addresses(after);
        for (int index = 0; index < before.size(); index++) {
            if (replaced.contains(index)) continue;
            var old = before.get(index);
            var updated = after.get(index + prefix);
            if (old instanceof SwitchPayload) continue;
            check(shape(old).replaceFirst(" offset=-?\\d+", "").equals(shape(updated).replaceFirst(" offset=-?\\d+", "")),
                    "native instruction retained: "+original+" at "+index);
            if (!(old instanceof OffsetInstruction)) continue;
            int oldDestination = targetIndex(before, oldAddresses, index);
            int newDestination = targetIndex(after, newAddresses, index + prefix);
            check(newDestination == oldDestination + prefix, "native branch reaches its original destination");
            if (before.get(oldDestination) instanceof SwitchPayload oldPayload) {
                check(after.get(newDestination) instanceof SwitchPayload, "original switch still reaches its payload");
                var oldCases = oldPayload.getSwitchElements();
                var newCases = ((SwitchPayload) after.get(newDestination)).getSwitchElements();
                check(oldCases.size() == newCases.size(), "native switch case count retained");
                for (int i = 0; i < oldCases.size(); i++) {
                    check(oldCases.get(i).getKey() == newCases.get(i).getKey()
                            && Arrays.binarySearch(newAddresses, newAddresses[index + prefix] + newCases.get(i).getOffset())
                            == Arrays.binarySearch(oldAddresses, oldAddresses[index] + oldCases.get(i).getOffset()) + prefix,
                            "native switch case reaches its original destination");
                }
            }
        }
    }

    private static int targetIndex(List<Instruction> instructions, int[] addresses, int index) {
        var branch = (OffsetInstruction) instructions.get(index);
        int result = Arrays.binarySearch(addresses, addresses[index] + branch.getCodeOffset());
        check(result >= 0, "native jump reaches an instruction boundary");
        return result;
    }

    private static int[] addresses(List<Instruction> instructions) {
        int[] result = new int[instructions.size()];
        int address = 0;
        for (int index = 0; index < instructions.size(); index++) {
            result[index] = address;
            address += instructions.get(index).getCodeUnits();
        }
        return result;
    }
}
