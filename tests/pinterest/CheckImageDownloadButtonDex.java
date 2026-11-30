import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
/** Validate independent image action hooks and native Save parameter liveness. */
class CheckImageDownloadButtonDex {
    static final String OWNER="Lapp/browzomje/extension/pinterest/ImageDownloadButton;", EXT=OWNER+"->";
    public static void main(String[] args)throws Exception {
        var before=CheckRegressionDex.read(args[0]);var after=CheckRegressionDex.read(args[1]);int binders=0,modules=0;
        var helper=after.get(OWNER);
        CheckRegressionDex.check(helper!=null&&AccessFlags.PUBLIC.isSet(helper.getAccessFlags()),"image action class callable from native code");
        for(var type:after.values()) {
            if(type.getType().startsWith("Lapp/browzomje/extension/"))continue;
            for(var method:type.getMethods()) {
                var code=CheckRegressionDex.code(method);
                for(int n=0;n<code.size();n++) {
                    String ref=CheckRegressionDex.ref(code.get(n));if(!ref.startsWith(EXT))continue;
                    var original=CheckRegressionDex.method(before,type.getType(),method.getName(),method.getParameterTypes().toString());
                    int frame=method.getImplementation().getRegisterCount();
                    CheckRegressionDex.check(frame==original.getImplementation().getRegisterCount(),"native Save frame retained");
                    var range=(RegisterRangeInstruction)code.get(n);
                    if(ref.equals(EXT+"bindButton(Ljava/lang/Object;ILjava/lang/Object;)V")) {
                        binders++;
                        CheckRegressionDex.check(range.getRegisterCount()==3&&range.getStartRegister()==frame-3,"binder, position and exact model passed without scratch registers");
                        CheckRegressionDex.check(n+1<code.size()&&code.get(n+1).getOpcode()==Opcode.RETURN_VOID,"image action bound after native Save callbacks");
                    } else if(ref.equals(EXT+"bindModule(Ljava/lang/Object;Ljava/lang/Object;)V")) {
                        modules++;CheckRegressionDex.check(n==0&&range.getRegisterCount()==2&&range.getStartRegister()==frame-2,"legacy module receives its current Pin");
                    } else throw new AssertionError("unexpected image action hook");
                }
            }
        }
        CheckRegressionDex.check(binders>0&&modules==1,"default binder and legacy module both hooked");
        var capability=CheckRegressionDex.code(CheckRegressionDex.method(after,OWNER,"available","[]"));
        CheckRegressionDex.check(capability.get(0) instanceof NarrowLiteralInstruction value&&value.getNarrowLiteral()==1,"settings capability enabled only by the selected patch");
        for(var method:helper.getMethods())if(method.getName().equals("bindButton")||method.getName().equals("bindModule"))CheckRegressionDex.check(AccessFlags.PUBLIC.isSet(method.getAccessFlags())&&AccessFlags.STATIC.isSet(method.getAccessFlags()),"public static native entry point");
        System.out.println("PASS independent image action DEX: exact model, native Save frame, public entries and legacy lifecycle");
    }
}
