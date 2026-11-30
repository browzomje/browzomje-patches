import java.util.*;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;

/** Compile alongside CheckRegressionDex; compare the exact original and patched APK. */
class CheckBoardPagingDex extends CheckRegressionDex {
    public static void main(String[] args) throws Exception {
        var before=read(args[0]);var after=read(args[1]);
        check(AccessFlags.PUBLIC.isSet(after.get(EXT+"BoardSelection;").getAccessFlags()),"native board binding class is public");
        int services=0, bindings=0;
        for(var type:after.values()) {
            if(type.getType().startsWith(EXT))continue;
            for(var m:type.getMethods()) {
                var instructions=code(m);
                for(int at=0;at<instructions.size();at++) {
                    var i=instructions.get(at);
                    if(ref(i).startsWith(EXT+"NativeBoardPager;->capture")) {
                        check(m.getName().equals("<init>"),"service capture restricted to consumers' constructors");
                        var r=(RegisterRangeInstruction)i;check(r.getRegisterCount()==1,"single native service parameter");
                        var original=method(before,type.getType(),m.getName(),m.getParameterTypes().toString());
                        int words=1;for(var p:m.getParameterTypes())words+=p.equals("J")||p.equals("D")?2:1;
                        int parameter=r.getStartRegister()-(m.getImplementation().getRegisterCount()-words);
                        check(parameter>0,"capture consumes a constructor parameter");
                        check(instructions.subList(0,at).stream().allMatch(prior -> ref(prior).startsWith(EXT+"NativeBoardPager;->capture")),"initialized service parameters captured before native code can reuse them");
                        services++;
                    }
                    if(ref(i).startsWith(EXT+"BoardSelection;->bind")) {
                        check(at>0,"board capture follows a native model-producing instruction");
                        var previous=instructions.get(at-1);
                        check(previous.getOpcode()==Opcode.IGET_OBJECT||previous.getOpcode()==Opcode.CHECK_CAST,"board model-producing opcode");
                        var r=(RegisterRangeInstruction)i;check(r.getRegisterCount()==1&&r.getStartRegister()==((OneRegisterInstruction)previous).getRegisterA(),"exact menu-bound board register");
                        bindings++;
                    }
                }
            }
        }
        check(services>0&&bindings>0,"required service and board identity hooks");
        var fields=code(method(after,EXT+"NativeBoardPager;","nativeFields","[]"));
        check(fields.size()==4 && fields.get(0).getOpcode()==Opcode.SGET_OBJECT && ref(fields.get(0)).contains("->BOARD_PIN_FEED:"),"native fields selection");
        check(fields.get(1).getOpcode()==Opcode.INVOKE_STATIC&&fields.get(2).getOpcode()==Opcode.MOVE_RESULT_OBJECT&&fields.get(3).getOpcode()==Opcode.RETURN_OBJECT,"native fields returned unchanged");
        var enabled=code(method(after,EXT+"NativeBoardPager;","enabled","[]"));
        check(enabled.get(0) instanceof NarrowLiteralInstruction literal && literal.getNarrowLiteral()==1,"paging enabled for supported target");
        System.out.println("PASS complete-board service capture, native field selection and menu identity registers");
    }
}
