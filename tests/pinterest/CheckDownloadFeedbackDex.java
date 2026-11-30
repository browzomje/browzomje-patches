import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;

/** Validate completion argument liveness and preserve every native writer/presenter instruction. */
class CheckDownloadFeedbackDex {
    static final String EXT="Lapp/browzomje/extension/pinterest/DownloadFeedback;->";
    public static void main(String[] args)throws Exception {
        var before=CheckRegressionDex.read(args[0]);var after=CheckRegressionDex.read(args[1]);
        int writers=0,lookups=0;
        for(var type:after.values()) {
            if(type.getType().startsWith("Lapp/browzomje/extension/"))continue;
            for(var method:type.getMethods()) {
                var code=CheckRegressionDex.code(method);
                for(int n=0;n<code.size();n++) {
                    String ref=CheckRegressionDex.ref(code.get(n));
                    if(!ref.startsWith(EXT))continue;
                    var original=CheckRegressionDex.method(before,type.getType(),method.getName(),method.getParameterTypes().toString());
                    var old=CheckRegressionDex.code(original);
                    int frame=method.getImplementation().getRegisterCount();
                    CheckRegressionDex.check(frame==original.getImplementation().getRegisterCount(),"native frame unchanged");
                    if(ref.startsWith(EXT+"nativeCallback")) {
                        writers++;
                        CheckRegressionDex.check(n==0&&code.size()==old.size()+3,"writer only wraps the callback at entry");
                        var range=(RegisterRangeInstruction)code.get(0);
                        CheckRegressionDex.check(range.getRegisterCount()==5&&range.getStartRegister()==frame-5,"all native writer inputs remain live");
                        CheckRegressionDex.check(code.get(1).getOpcode()==Opcode.MOVE_RESULT_OBJECT&&((OneRegisterInstruction)code.get(1)).getRegisterA()==frame-1,"result replaces only the callback");
                        CheckRegressionDex.check(code.get(2).getOpcode()==Opcode.CHECK_CAST&&((OneRegisterInstruction)code.get(2)).getRegisterA()==frame-1&&CheckRegressionDex.ref(code.get(2)).equals(method.getParameterTypes().getLast().toString()),"native callback type restored");
                        for(int i=0;i<old.size();i++)CheckRegressionDex.check(CheckRegressionDex.shape(old.get(i)).equals(CheckRegressionDex.shape(code.get(i+3))),"native writer body preserved");
                    } else if(ref.startsWith(EXT+"getString")) {
                        lookups++;
                        CheckRegressionDex.check(old.size()==code.size(),"presenter only replaces resource lookup");
                        for(int i=0;i<old.size();i++) {
                            if(CheckRegressionDex.ref(code.get(i)).startsWith(EXT+"getString")) {
                                CheckRegressionDex.check(CheckRegressionDex.ref(old.get(i)).equals("Landroid/content/res/Resources;->getString(I)Ljava/lang/String;"),"original framework resource lookup");
                                var a=(FiveRegisterInstruction)old.get(i);var b=(FiveRegisterInstruction)code.get(i);
                                CheckRegressionDex.check(a.getRegisterCount()==2&&b.getRegisterCount()==2&&a.getRegisterC()==b.getRegisterC()&&a.getRegisterD()==b.getRegisterD(),"resources and ID registers unchanged");
                            } else CheckRegressionDex.check(CheckRegressionDex.shape(old.get(i)).equals(CheckRegressionDex.shape(code.get(i))),"presenter body preserved");
                        }
                    }
                }
            }
        }
        String handler=null;
        for(var type:after.values())if(!type.getType().startsWith("Lapp/browzomje/extension/"))for(var method:type.getMethods())
            if(CheckRegressionDex.code(method).stream().anyMatch(i->CheckRegressionDex.ref(i).startsWith("Lapp/browzomje/extension/pinterest/NativeImageDownload;->intercept")))handler=type.getType();
        CheckRegressionDex.check(handler!=null,"native image request handler resolved");
        int gates=0;
        for(var type:before.values())for(var method:type.getMethods()) {
            if(!method.getReturnType().equals("V")||!method.getParameterTypes().toString().equals("[Landroid/net/Uri;]"))continue;
            var old=CheckRegressionDex.code(method);
            if(old.stream().noneMatch(i->i instanceof ReferenceInstruction r&&r.getReference() instanceof FieldReference f&&f.getName().equals("pin_image_download_success")))continue;
            for(int n=0;n<old.size();n++) {
                if(old.get(n).getOpcode()!=Opcode.IGET_BOOLEAN||!(old.get(n) instanceof ReferenceInstruction r)||!(r.getReference() instanceof FieldReference f)||!f.getDefiningClass().equals(handler))continue;
                gates++;
                var patched=CheckRegressionDex.method(after,type.getType(),method.getName(),method.getParameterTypes().toString());var full=CheckRegressionDex.code(patched);
                CheckRegressionDex.check(CheckRegressionDex.ref(full.get(0)).equals(EXT+"finishAttempt(Ljava/lang/Object;)V"),"native success cleans immediate progress");
                var cleanup=(RegisterRangeInstruction)full.get(0);
                CheckRegressionDex.check(cleanup.getRegisterCount()==1&&cleanup.getStartRegister()==patched.getImplementation().getRegisterCount()-2,"cleanup receives native handler receiver");
                var code=full.subList(1,full.size());
                CheckRegressionDex.check(old.size()==code.size()&&method.getImplementation().getRegisterCount()==patched.getImplementation().getRegisterCount(),"native success frame and instruction count preserved");
                CheckRegressionDex.check(code.get(n).getOpcode()==Opcode.CONST_4&&((NarrowLiteralInstruction)code.get(n)).getNarrowLiteral()==1&&((OneRegisterInstruction)code.get(n)).getRegisterA()==((OneRegisterInstruction)old.get(n)).getRegisterA(),"native success/cleanup branch selected without promotion");
                for(int at=0;at<old.size();at++)if(at!=n)CheckRegressionDex.check(CheckRegressionDex.shape(old.get(at)).equals(CheckRegressionDex.shape(code.get(at))),"native success cleanup and callbacks retained");
            }
        }
        CheckRegressionDex.check(gates==1,"one native post-image success gate");
        var container=before.get("Lcom/pinterest/gestalt/toast/PinterestToastContainer;");
        int dismiss=0;
        for(var m:container.getMethods())if(m.getReturnType().equals("Z")&&m.getParameterTypes().toString().equals("[Landroid/view/View;]")&&!AccessFlags.STATIC.isSet(m.getAccessFlags()))dismiss++;
        CheckRegressionDex.check(dismiss==1,"unambiguous native owned-toast dismissal contract");
        String textModel=null;
        var startup=CheckRegressionDex.code(CheckRegressionDex.method(after,"Lcom/pinterest/ReleaseHiltApplication;","onCreate","[]"));
        for(int n=1;n<startup.size();n++)if(CheckRegressionDex.ref(startup.get(n)).contains("MorpheRuntimeNames;->setTextToastClass")) {
            CheckRegressionDex.check(startup.get(n-1) instanceof ReferenceInstruction r&&r.getReference() instanceof StringReference,"text model name delivered");
            textModel="L"+((StringReference)((ReferenceInstruction)startup.get(n-1)).getReference()).getString().replace('.','/')+";";
        }
        CheckRegressionDex.check(textModel!=null,"native text model resolved");
        int requiredSetters=0;
        for(String owner=textModel;owner!=null&&!owner.equals("Ljava/lang/Object;");owner=before.get(owner).getSuperclass()) {
            for(var m:before.get(owner).getMethods())if(!m.getName().startsWith("<")&&m.getReturnType().equals("V")&&m.getParameterTypes().isEmpty()&&!AccessFlags.STATIC.isSet(m.getAccessFlags())) {
                requiredSetters++;
                CheckRegressionDex.check(CheckRegressionDex.code(m).stream().anyMatch(i->i.getOpcode()==Opcode.IPUT_BOOLEAN),"required-delivery setter writes native flag");
            }
        }
        CheckRegressionDex.check(requiredSetters==1,"unambiguous repeated-toast filter bypass contract");
        CheckRegressionDex.check(writers==1&&lookups==3,"required native writer and three presenter lookups");
        System.out.println("PASS image feedback DEX: native callback range, resource arguments, direct success/cleanup and owned-toast dismissal");
    }
}
