import java.io.File;
import java.util.ArrayList;
import java.util.List;

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;

class CheckMenusDex {
    private static final String EXTENSION = "Lapp/browzomje/extension/pinterest/";

    private static List<Instruction> method(String apk, String owner, String name) throws Exception {
        return method(apk, owner, name, null);
    }

    private static List<Instruction> method(String apk, String owner, String name, String parameters) throws Exception {
        var dex = DexFileFactory.loadDexContainer(new File(apk), Opcodes.getDefault());
        for (String entry : dex.getDexEntryNames()) {
            if (!entry.matches("classes[0-9]*\\.dex")) continue;
            for (var type : dex.getEntry(entry).getDexFile().getClasses()) {
                if (!type.getType().equals(owner)) continue;
                for (var method : type.getMethods()) {
                    if (!method.getName().equals(name) || parameters != null && !method.getParameterTypes().toString().equals(parameters)) continue;
                    var instructions = new ArrayList<Instruction>();
                    method.getImplementation().getInstructions().forEach(instructions::add);
                    return instructions;
                }
            }
        }
        throw new AssertionError("Method missing: " + owner + name);
    }

    private static int find(List<Instruction> code, String target) {
        int found = -1;
        for (int index = 0; index < code.size(); index++) {
            if (!(code.get(index) instanceof ReferenceInstruction ref)
                    || !ref.getReference().toString().startsWith(target)) continue;
            check(found < 0, "duplicate call " + target);
            found = index;
        }
        return found;
    }

    private static void check(boolean success, String description) {
        if (!success) throw new AssertionError(description);
    }

    private static List<Instruction> listForConfig(String apk, boolean latest, boolean newest) throws Exception {
        return newest ? method(apk, "Lbbr;", "l") : latest ? method(apk, "Lk1r;", "onEventMainThread", "[Lop80;]") : method(apk, "Lja3/u0;", "l");
    }

    public static void main(String[] args) throws Exception {
        String before = args[0], after = args[1];
        boolean newest = args.length > 2 && args[2].equals("14.47.0");
        boolean latest = newest || args.length > 2 && args[2].equals("14.46.0");
        String boardOwner = newest ? "Lbh5;" : latest ? "Lnf5;" : "Ldy0/b;";
        String rowOwner = newest ? "Lv8v;" : latest ? "Lbuu;" : "Lt93/y;";
        var board = method(after, boardOwner, "a");
        int boardIcon = find(board, EXTENSION + "BoardMenuRowFactory;->boardOptionIcon");
        check(boardIcon >= 0 && find(method(before, boardOwner, "a"), EXTENSION) < 0, "board builder hook");
        var iconCall = (FiveRegisterInstruction) board.get(boardIcon);
        check(iconCall.getRegisterCount() == 2 && iconCall.getRegisterC() == (latest ? 4 : 3)
                && iconCall.getRegisterD() == (latest ? 7 : 5), "native board enum and dead scratch registers");
        int configure = find(listForConfig(after, latest, newest), EXTENSION + "ComposePinDownload;->configure");
        check(configure == 2, "native list types configured before the original entry code");
        var rowCtor = (RegisterRangeInstruction) board.get(find(board, rowOwner + "-><init>"));
        check(rowCtor.getStartRegister() == 9 && rowCtor.getRegisterCount() == 12, "native board row arguments");

        var saved = method(after, newest ? "Lhtx;" : latest ? "Lmcx;" : "Lia3/s0;", "<init>");
        int saveGate = find(saved, EXTENSION + "SavedPinMenu;->canRepin");
        check(saveGate >= 0 && saved.get(saveGate - 1).getOpcode() == Opcode.IGET_BOOLEAN
                && saved.get(saveGate + 1).getOpcode() == Opcode.MOVE_RESULT
                && saved.get(saveGate + 2).getOpcode() == Opcode.IPUT_BOOLEAN, "native repin capability transformation");

        var list = newest ? method(after, "Lbbr;", "l") : latest ? method(after, "Lk1r;", "onEventMainThread", "[Lop80;]") : method(after, "Lja3/u0;", "l");
        var append = (RegisterRangeInstruction) list.get(find(list, EXTENSION + "ComposePinDownload;->append"));
        check(append.getStartRegister() == (latest && !newest ? 69 : 38) && append.getRegisterCount() == 1, "native Compose action list");

        var effect = method(after, newest ? "Ln9r;" : latest ? "Lrvq;" : "Lja3/g;", "invokeSuspend");
        int download = find(effect, EXTENSION + "ComposePinDownload;->download");
        var call = (FiveRegisterInstruction) effect.get(download);
        check(call.getRegisterCount() == 2 && call.getRegisterC() == (latest ? 14 : 1) && call.getRegisterD() == (latest ? 7 : 5),
                "selected option and Pin model registers");
        check(effect.get(download + 2).getOpcode() == Opcode.IF_EQZ
                && effect.get(download + 4).getOpcode() == Opcode.RETURN_OBJECT
                && effect.get(download + 5).getOpcode() == Opcode.SGET_OBJECT, "native action branch retained");
        var jump = (OffsetInstruction) effect.get(download + 2);
        int nativeTarget = effect.subList(download + 2, download + 5).stream().mapToInt(Instruction::getCodeUnits).sum();
        check(jump.getCodeOffset() == nativeTarget, "branch reaches the original native option instruction");
        System.out.println("PASS native board row, saved-pin capability, and Compose selection DEX");
    }
}
