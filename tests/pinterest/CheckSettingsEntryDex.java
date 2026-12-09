import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.SwitchPayload;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;

/** Validate the settings entry and the selected Pin passed to the radial download hook. */
class CheckSettingsEntryDex extends CheckRegressionDex {
    private static final String UTILS = EXT + "PinterestUtils;->";
    private static final String ROW_CLASS = EXT + "MorpheRuntimeNames;->setSettingsRowClass(Ljava/lang/String;)V";
    private static final String APPEND = UTILS + "appendMorpheSettingsEntry(Ljava/lang/Object;)V";
    private static final String CLEANUP = UTILS + "removeLoginHeader(Ljava/lang/Object;)V";
    private static final String ICONS = EXT + "AccountMenuIcons;->schedule(Landroid/view/View;)V";
    private static final String SELECTION = UTILS + "bindContextMenuDownloadSelection";

    record CallSite(Method method, int index) {}
    record Branch(int originalTarget, int patchedTarget) {}

    public static void main(String[] args) throws Exception {
        var original = read(args[0]);
        var patched = read(args[1]);
        String version = args[2];
        boolean usesCallback = Set.of("14.46.0", "14.47.0").contains(version);
        String selectionSignature = SELECTION+"("+"Ljava/lang/Object;".repeat(usesCallback ? 3 : 2)+")V";
        var calls = nativeCalls(patched, Set.of(ROW_CLASS, APPEND, CLEANUP, ICONS, selectionSignature));
        var externalRow = externalRow(original);
        check(externalRow.getInterfaces().size() == 1, "external-link row has one native row interface");
        String rowInterface = externalRow.getInterfaces().get(0);
        checkSettingsList(original, calls, externalRow.getType(), rowInterface, version);
        checkIconBinding(original, calls.get(ICONS), rowInterface);
        checkRadialSelection(original, calls.get(selectionSignature), usesCallback);
        if (usesCallback) checkAccountActions(original, patched);
        System.out.println("PASS "+version+": settings row class, list and icon hooks, native instructions, and radial selection registers");
    }

    private static void checkAccountActions(Map<String, ClassDef> original, Map<String, ClassDef> patched) {
        String target = EXT+"AccountSwitcherActions;->bind(Ljava/lang/Object;Ljava/lang/Object;Z)V";
        CallSite site = nativeCalls(patched, Set.of(target)).get(target);
        Method source = originalMethod(original, site.method());
        check(source.getDefiningClass().equals("Lcom/pinterest/feature/account/view/AccountSwitcherRowView;")
                && source.getParameterTypes().size() == 2 && source.getParameterTypes().get(1).equals("Z"),
                "account action hook belongs to the native model/current-account binder");
        String model = source.getParameterTypes().get(0).toString();
        check(original.get(model).getFields().iterator().hasNext(), "native account model exists");
        boolean hasId = false;
        for (var field : original.get(model).getFields()) if (field.getName().equals("a") && field.getType().equals("Ljava/lang/String;")) hasId = true;
        check(hasId, "saved-login identity is the native string ID field");
        check(site.index() == 0, "capture original current-account boolean before register reuse");
        checkRange(site, source.getImplementation().getRegisterCount() - 3, 3);
        compareNative(source, site.method(), Set.of(0), false);
        check(code(source).stream().anyMatch(i -> ref(i).equals("Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V")),
                "native row switch callback remains in the binder");
        String modalTarget = EXT+"AccountSwitcherActions;->bindInactive(Ljava/lang/Object;Ljava/lang/Object;)V";
        CallSite modal = nativeCalls(patched, Set.of(modalTarget)).get(modalTarget);
        Method modalSource = originalMethod(original, modal.method());
        var modalBefore = code(modalSource);
        var modalAfter = code(modal.method());
        var bind = (FiveRegisterInstruction) modalAfter.get(modal.index());
        var nativeSetter = (FiveRegisterInstruction) modalAfter.get(modal.index() - 1);
        var nativeCtor = (RegisterRangeInstruction) modalAfter.get(modal.index() - 2);
        check(bind.getRegisterCount() == 2 && bind.getRegisterC() == nativeSetter.getRegisterC()
                && bind.getRegisterD() == nativeCtor.getStartRegister() + 3,
                "long-press modal receives exact native row and saved-account model");
        check(ref(modalAfter.get(modal.index()-1)).startsWith("Lcom/pinterest/ui/components/users/UserRep;->")
                && ref(modalAfter.get(modal.index()-1)).endsWith("(Lkotlin/jvm/functions/Function0;)V"),
                "modal decoration follows the native inactive-account switch callback");
        check(modalAfter.get(modal.index()+1).getOpcode() == Opcode.GOTO, "current-account branch bypasses decoration");
        String footerSchedule = EXT+"AccountSwitcherFooter;->schedule(Ljava/lang/Object;Ljava/lang/Object;)V";
        CallSite footer = nativeCalls(patched, Set.of(footerSchedule)).get(footerSchedule);
        check(footer.method().equals(modal.method()) && footer.index() == 3, "account-list row captures original fragment and view at entry");
        checkRange(footer, modalSource.getImplementation().getRegisterCount() - 3, 2);
        check(ref(modalAfter.get(2)).equals(EXT+"AccountSwitcherFooter;->configure(Ljava/lang/String;Ljava/lang/Class;)V"), "native Add Account navigation configured before scheduling");
        compareNative(modalSource, modal.method(), Set.of(0, 1, 2, 3, modal.index()), false);
        String getter = ((com.android.tools.smali.dexlib2.iface.reference.StringReference)((ReferenceInstruction)modalAfter.get(0)).getReference()).getString();
        String transition = ((com.android.tools.smali.dexlib2.iface.reference.TypeReference)((ReferenceInstruction)modalAfter.get(1)).getReference()).getType();
        check(getter.equals(modal.method().getDefiningClass().equals("Leb;") ? "U8" : "Q8"), "correct version-specific inherited router getter");
        check(original.get(transition) != null, "native transition class exists");
        boolean transitionField = false;
        for (var field : original.get(transition).getFields()) if (field.getName().equals("DEFAULT_TRANSITION_WITHOUT_ALPHA_ANIMATION")) transitionField = true;
        check(transitionField, "native transition enum constant exists");
        method(original, transition, "getValue", "[]");
        method(original, "Lcom/pinterest/navigation/Navigation;", "J", "[Lcom/pinterest/framework/screens/ScreenLocation;, Ljava/lang/String;, I]");
        var location = original.get("Lcom/pinterest/settingsAccount/framework/screens/SettingsAccountFeatureLocation;");
        boolean addLocation = false;
        for (var field : location.getFields()) if (field.getName().equals("SETTINGS_ADD_ACCOUNT")) addLocation = true;
        check(addLocation, "native Add Account location exists");
        String nativeModal = "Lcom/pinterest/gestalt/modalAlert/GestaltModalAlert;";
        String nativeState = "Lcom/pinterest/gestalt/modalAlert/b;";
        method(original, nativeModal, "<init>", "[Landroid/content/Context;, Landroid/util/AttributeSet;]");
        field(original, nativeModal, "a", "Lkotlin/jvm/functions/Function1;");
        field(original, nativeModal, "b", "Lkotlin/jvm/functions/Function1;");
        String plain = null;
        for (var f : original.get(nativeModal).getFields()) if (f.getName().equals("p")) plain = f.getType();
        check(plain != null, "native plain text wrapper from modal defaults");
        method(original, plain, "<init>", "[Ljava/lang/String;]");
        int readers=0, renderers=0, constructors=0;
        for (var m : original.get(nativeModal).getMethods()) {
            if (m.getParameterTypes().isEmpty() && m.getReturnType().equals(nativeState)) readers++;
            if (m.getParameterTypes().toString().equals("["+nativeState+"]") && m.getReturnType().equals("V")) renderers++;
        }
        for (var m : original.get(nativeState).getMethods()) if (m.getName().equals("<init>") && m.getParameterTypes().size()==11) constructors++;
        check(readers==1 && renderers==1 && constructors==1, "unambiguous native Gestalt state/renderer contracts");
        for (String name : List.of("f","g","i")) field(original,nativeState,name,null);
        boolean exactModel = modalBefore.stream().anyMatch(i -> ref(i).equals(model) && i.getOpcode() == Opcode.CHECK_CAST
                && i instanceof OneRegisterInstruction register && register.getRegisterA() == bind.getRegisterD());
        check(exactModel, "modal saved-account register matches the native model cast");
        var bridge = code(method(patched, EXT+"PinterestUtils;", "bindContextMenuDownloadSelection",
                "[Ljava/lang/Object;, Ljava/lang/Object;, Ljava/lang/Object;]"));
        check(bridge.stream().anyMatch(i -> ref(i).equals(EXT+"ContextMenuDownload;->bindSelection(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V")),
                "radial bridge retains both event and optional callback");
    }

    private static ClassDef externalRow(Map<String, ClassDef> original) {
        var matches = new ArrayList<ClassDef>();
        for (var owner : original.values()) {
            for (var method : owner.getMethods()) {
                if (!method.getName().equals("<init>")
                        || !method.getParameterTypes().toString().equals("[Ljava/lang/String;]")) continue;
                if (code(method).stream().anyMatch(instruction -> instruction instanceof ReferenceInstruction ref
                        && ref.getReference() instanceof FieldReference field
                        && field.getName().equals("settings_menu_teen_safety_resources"))) {
                    matches.add(owner);
                }
            }
        }
        check(matches.size() == 1, "one native Teen Safety Resources row class");
        return matches.get(0);
    }

    private static void checkSettingsList(Map<String, ClassDef> original, Map<String, CallSite> calls,
            String externalRow, String rowInterface, String version) {
        var builder = calls.get(ROW_CLASS);
        var nativeMethod = originalMethod(original, builder.method());
        var nativeCode = code(nativeMethod);
        var changed = code(builder.method());
        check(nativeMethod.getReturnType().equals("Ljava/lang/Object;")
                && nativeMethod.getParameterTypes().toString().equals("[Ljava/lang/Object;]"),
                "settings list is built by the native function");
        check(nativeCode.stream().anyMatch(i -> ref(i).equals(externalRow + "-><init>(Ljava/lang/String;)V")),
                "settings list constructs the native external-link row");
        check(builder.index() == 1 && changed.get(0) instanceof ReferenceInstruction constant
                && constant.getReference() instanceof StringReference string
                && string.getString().equals(externalRow.substring(1, externalRow.length() - 1).replace('/', '.')),
                "runtime receives exact native external-link class at method entry");
        check(changed.get(0) instanceof OneRegisterInstruction load
                && changed.get(1) instanceof FiveRegisterInstruction call && call.getRegisterCount() == 1
                && call.getRegisterC() == load.getRegisterA()
                && load.getRegisterA() < builder.method().getImplementation().getRegisterCount() - 2,
                "class constant uses a local and reaches the runtime setter");

        var headerOwners = new HashMap<String, Integer>();
        for (var instruction : nativeCode) {
            String header = sectionConstructor(instruction, original, rowInterface);
            if (header != null) headerOwners.merge(header, 1, Integer::sum);
        }
        var header = headerOwners.entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue));
        check(header.isPresent() && header.get().getValue() > 1, "section header class occurs repeatedly");
        String headerType = header.orElseThrow().getKey();
        int firstHeader = 0;
        while (!headerType.equals(sectionConstructor(nativeCode.get(firstHeader), original, rowInterface))) firstHeader++;
        int listAdd = firstHeader + 1;
        while (listAdd < nativeCode.size() && !ref(nativeCode.get(listAdd)).endsWith("->add(Ljava/lang/Object;)Z")) listAdd++;
        check(listAdd < nativeCode.size() && nativeCode.get(listAdd) instanceof FiveRegisterInstruction,
                "native section header is appended to the list");
        var append = calls.get(APPEND);
        check(append.method().toString().equals(builder.method().toString()) && append.index() == listAdd + 3,
                "Morphe row is appended immediately after the first native section header");
        var add = (FiveRegisterInstruction) nativeCode.get(listAdd);
        var headerConstructor = (FiveRegisterInstruction) nativeCode.get(firstHeader);
        check(add.getRegisterD() == headerConstructor.getRegisterC(), "native add receives the section header object");
        checkRange(append, add.getRegisterC(), 1);

        var cleanup = calls.get(CLEANUP);
        check(cleanup.method().toString().equals(builder.method().toString())
                && cleanup.index() + 1 < changed.size()
                && changed.get(cleanup.index() + 1).getOpcode() == Opcode.RETURN_OBJECT,
                "cleanup operates on the native return object");
        checkRange(cleanup, ((OneRegisterInstruction) changed.get(cleanup.index() + 1)).getRegisterA(), 1);
        compareNative(nativeMethod, builder.method(), Set.of(0, 1, append.index(), cleanup.index()),
                version.equals("14.44.0"));
    }

    private static String sectionConstructor(Instruction instruction, Map<String, ClassDef> original, String rowInterface) {
        if (!(instruction instanceof ReferenceInstruction ref) || !(ref.getReference() instanceof MethodReference method)
                || !method.getName().equals("<init>") || !method.getParameterTypes().toString().equals("[I]")) return null;
        var owner = original.get(method.getDefiningClass());
        return owner != null && owner.getInterfaces().contains(rowInterface) ? owner.getType() : null;
    }

    private static void checkIconBinding(Map<String, ClassDef> original, CallSite hook, String rowInterface) {
        Method binder = originalMethod(original, hook.method());
        var view = original.get(binder.getDefiningClass());
        check(view.getSuperclass().equals("Landroidx/constraintlayout/widget/ConstraintLayout;")
                && binder.getParameterTypes().toString().equals("["+rowInterface+"]"),
                "icon hook is installed on a native settings row view binder");
        check(hook.index() == 0, "row icon hook runs before the binder can reuse the receiver register");
        checkRange(hook, binder.getImplementation().getRegisterCount() - 2, 1);
        compareNative(binder, hook.method(), Set.of(0), false);
    }

    private static void checkRadialSelection(Map<String, ClassDef> original, CallSite hook, boolean usesCallback) {
        Method nativeMethod = originalMethod(original, hook.method());
        check(nativeMethod.getDefiningClass().equals("Lcom/pinterest/ui/menu/ContextMenuView;")
                && nativeMethod.getReturnType().equals("V") && nativeMethod.getParameterTypes().size() == 2,
                "selection hook belongs to the native two-argument menu method");
        var instructions = code(hook.method());
        check(instructions.subList(0, hook.index()).stream()
                .allMatch(i -> ref(i).startsWith(EXT+"QuickSave;->bindRadial(")),
                "selected Pin hook executes before native code can overwrite the input registers");
        checkRange(hook, nativeMethod.getImplementation().getRegisterCount() - 3, usesCallback ? 3 : 2);
    }

    private static Map<String, CallSite> nativeCalls(Map<String, ClassDef> types, Set<String> targets) {
        var matches = new HashMap<String, CallSite>();
        for (var owner : types.values()) {
            if (owner.getType().startsWith(EXT)) continue;
            for (var method : owner.getMethods()) {
                if (method.getImplementation() == null) continue;
                int index = 0;
                for (var instruction : method.getImplementation().getInstructions()) {
                    if ((instruction.getOpcode() == Opcode.INVOKE_STATIC
                            || instruction.getOpcode() == Opcode.INVOKE_STATIC_RANGE)
                            && instruction instanceof ReferenceInstruction ref
                            && ref.getReference() instanceof MethodReference reference
                            && reference.getDefiningClass().startsWith(EXT)) {
                        String target = reference.toString();
                        if (targets.contains(target)) {
                            check(matches.putIfAbsent(target, new CallSite(method, index)) == null,
                                    "duplicate native call to "+target);
                        }
                    }
                    index++;
                }
            }
        }
        for (String target : targets) check(matches.containsKey(target), "missing native call to "+target);
        return matches;
    }

    private static Method originalMethod(Map<String, ClassDef> original, Method patched) {
        return method(original, patched.getDefiningClass(), patched.getName(), patched.getParameterTypes().toString());
    }

    private static void checkRange(CallSite call, int expectedRegister, int expectedCount) {
        var instruction = code(call.method()).get(call.index());
        check(instruction.getOpcode() == Opcode.INVOKE_STATIC_RANGE && instruction instanceof RegisterRangeInstruction range
                && range.getStartRegister() == expectedRegister && range.getRegisterCount() == expectedCount,
                "hook uses the native argument register range: "+ref(instruction));
    }

    private static void compareNative(Method original, Method patched, Set<Integer> injected, boolean hasAccountGuard) {
        check(original.getImplementation().getRegisterCount() == patched.getImplementation().getRegisterCount(),
                "native register frame retained");
        var before = code(original);
        var after = code(patched);
        var oldAddresses = addresses(before);
        var newAddresses = addresses(after);
        var retained = new ArrayList<Integer>();
        for (int i = 0; i < after.size(); i++) {
            if (!injected.contains(i)) retained.add(i);
        }
        var targets = new HashMap<Integer, Integer>();
        var branches = new ArrayList<Branch>();
        int oldIndex = 0;
        int newIndex = 0;
        int bypassed = 0;
        while (oldIndex < before.size() && newIndex < retained.size()) {
            var old = before.get(oldIndex);
            int patchedIndex = retained.get(newIndex);
            var replacement = after.get(patchedIndex);
            if (nativeShape(old).equals(nativeShape(replacement))) {
                int oldAddress = oldAddresses[oldIndex];
                int newAddress = newAddresses[patchedIndex];
                if (old.getOpcode() == Opcode.RETURN_OBJECT && patchedIndex > 0
                        && ref(after.get(patchedIndex - 1)).equals(CLEANUP)) {
                    targets.put(oldAddress, newAddresses[patchedIndex - 1]);
                } else {
                    targets.put(oldAddress, newAddress);
                }
                if (old instanceof OffsetInstruction oldBranch && replacement instanceof OffsetInstruction newBranch) {
                    branches.add(new Branch(oldAddress+oldBranch.getCodeOffset(), newAddress+newBranch.getCodeOffset()));
                }
                oldIndex++;
                newIndex++;
            } else if (old.getOpcode() == Opcode.NOP && oldIndex+1 < before.size()
                    && before.get(oldIndex+1) instanceof SwitchPayload) {
                oldIndex++;
            } else if (replacement.getOpcode() == Opcode.NOP && newIndex+1 < retained.size()
                    && after.get(retained.get(newIndex+1)) instanceof SwitchPayload) {
                newIndex++;
            } else {
                check(hasAccountGuard && bypassed == 0 && old.getOpcode() == Opcode.IF_EQZ
                        && replacement.getOpcode() == Opcode.NOP && oldIndex+2 < before.size()
                        && before.get(oldIndex+1).getOpcode() == Opcode.SGET_OBJECT
                        && ref(before.get(oldIndex+2)).endsWith("->add(Ljava/lang/Object;)Z"),
                        "native settings instruction retained at " + oldIndex + ": " + old.getOpcode());
                targets.put(oldAddresses[oldIndex], newAddresses[patchedIndex]);
                bypassed++;
                oldIndex++;
                newIndex++;
            }
        }
        check(oldIndex == before.size() && newIndex == retained.size(), "native settings instruction sequence retained");
        check(bypassed == (hasAccountGuard ? 1 : 0), "only the expected account row bypass is present");
        for (var branch : branches) {
            check(Integer.valueOf(branch.patchedTarget()).equals(targets.get(branch.originalTarget())),
                    "native settings branch retains its original destination");
        }
    }

    private static int[] addresses(List<Instruction> instructions) {
        int[] addresses = new int[instructions.size()];
        int address = 0;
        for (int index = 0; index < instructions.size(); index++) {
            addresses[index] = address;
            address += instructions.get(index).getCodeUnits();
        }
        return addresses;
    }

    private static String nativeShape(Instruction instruction) {
        // Inserting calls relocates branch offsets and switch destinations.
        if (instruction instanceof SwitchPayload payload) {
            return instruction.getOpcode() + payload.getSwitchElements().stream().map(element -> element.getKey()).toList().toString();
        }
        return shape(instruction).replaceFirst(" offset=-?\\d+", "");
    }
}
