import java.io.File;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.ArrayPayload;
import com.android.tools.smali.dexlib2.iface.reference.*;

/** Run after applying defaults plus Quick save on each supported original. */
class CheckRegressionDex {
    static final String EXT = "Lapp/browzomje/extension/pinterest/";
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static Map<String,ClassDef> read(String apk) throws Exception {
        var result = new HashMap<String,ClassDef>();
        var dex = DexFileFactory.loadDexContainer(new File(apk), Opcodes.getDefault());
        for (var entry : dex.getDexEntryNames()) for (var type : dex.getEntry(entry).getDexFile().getClasses())
            result.putIfAbsent(type.getType(), type);
        return result;
    }
    static Method method(Map<String,ClassDef> types, String owner, String name, String parameters) {
        var type = types.get(owner);
        check(type != null, "missing class " + owner);
        for (var m : type.getMethods()) if (m.getName().equals(name) && (parameters == null || m.getParameterTypes().toString().equals(parameters))) return m;
        throw new AssertionError("missing method " + owner + "->" + name + parameters);
    }
    static List<Instruction> code(Method method) {
        var result = new ArrayList<Instruction>();
        if (method.getImplementation() != null) method.getImplementation().getInstructions().forEach(result::add);
        return result;
    }
    static String ref(Instruction i) { return i instanceof ReferenceInstruction r ? r.getReference().toString() : ""; }
    static String shape(Instruction i) {
        var s = new StringBuilder(i.getOpcode().name());
        if (i instanceof OneRegisterInstruction r) s.append(" a=").append(r.getRegisterA());
        if (i instanceof TwoRegisterInstruction r) s.append(" b=").append(r.getRegisterB());
        if (i instanceof ThreeRegisterInstruction r) s.append(" c=").append(r.getRegisterC());
        if (i instanceof FiveRegisterInstruction r) s.append(List.of(r.getRegisterCount(),r.getRegisterC(),r.getRegisterD(),r.getRegisterE(),r.getRegisterF(),r.getRegisterG()));
        if (i instanceof RegisterRangeInstruction r) s.append(" range=").append(r.getStartRegister()).append(":").append(r.getRegisterCount());
        if (i instanceof WideLiteralInstruction r) s.append(" literal=").append(r.getWideLiteral());
        if (i instanceof OffsetInstruction r) s.append(" offset=").append(r.getCodeOffset());
        if (i instanceof ReferenceInstruction) s.append(" ref=").append(ref(i));
        if (i instanceof SwitchPayload p) for (var e : p.getSwitchElements()) s.append(" case=").append(e.getKey()).append(":").append(e.getOffset());
        if (i instanceof ArrayPayload p) s.append(p.getElementWidth()).append(p.getArrayElements());
        return s.toString();
    }
    static void same(Method a, Method b) {
        check(code(a).stream().map(CheckRegressionDex::shape).toList().equals(code(b).stream().map(CheckRegressionDex::shape).toList()), "native account code changed: " + a);
        if(a.getImplementation()!=null) check(a.getImplementation().getRegisterCount()==b.getImplementation().getRegisterCount(), "native account frame changed");
    }
    static void field(Map<String,ClassDef> types,String owner,String name,String descriptor) {
        check(types.containsKey(owner), "runtime class " + owner);
        for(var f:types.get(owner).getFields()) if(f.getName().equals(name) && (descriptor==null||f.getType().equals(descriptor))) return;
        throw new AssertionError("runtime field " + owner + name);
    }
    static void storage(Map<String,ClassDef> before, Map<String,ClassDef> after) {
        String nativeInsert="Landroid/content/ContentResolver;->insert(Landroid/net/Uri;Landroid/content/ContentValues;)Landroid/net/Uri;";
        int storageHooks=0;
        for(var type:after.values()) {if(type.getType().startsWith(EXT))continue;for(var m:type.getMethods()) {var code=code(m);for(int n=0;n<code.size();n++)if(ref(code.get(n)).startsWith(EXT+"NativeImageStorage;->insert")) {
            storageHooks++;var old=code(method(before,type.getType(),m.getName(),m.getParameterTypes().toString()));
            check(old.size()==code.size()&&ref(old.get(n)).equals(nativeInsert),"native insert replaced in place");
            var a=(FiveRegisterInstruction)old.get(n);var b=(FiveRegisterInstruction)code.get(n);
            check(a.getRegisterC()==b.getRegisterC()&&a.getRegisterD()==b.getRegisterD()&&a.getRegisterE()==b.getRegisterE(),"native insert values preserved");
            for(int j=0;j<old.size();j++) if(j!=n)check(shape(old.get(j)).equals(shape(code.get(j))),"native writer callbacks and surrounding code preserved");
        }}}
        check(storageHooks==1,"one required native image destination hook");
        int legacyHooks=0;
        for(var type:after.values()) {if(type.getType().startsWith(EXT))continue;for(var m:type.getMethods()) {
            var instructions=code(m);
            for(int n=0;n<instructions.size();n++)if(ref(instructions.get(n)).startsWith(EXT+"NativeImageStorage;->legacyDirectory")) {
                legacyHooks++;
                check(n>0&&ref(instructions.get(n-1)).equals("Ljava/io/File;-><init>(Ljava/io/File;Ljava/lang/String;)V"),"legacy hook follows the native directory constructor");
                var ctor=(FiveRegisterInstruction)instructions.get(n-1);
                var hook=(RegisterRangeInstruction)instructions.get(n);
                check(hook.getRegisterCount()==1&&hook.getStartRegister()==ctor.getRegisterC(),"legacy native File receiver preserved");
                check(instructions.get(n+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT&&((OneRegisterInstruction)instructions.get(n+1)).getRegisterA()==ctor.getRegisterC(),"legacy directory result retained");
                var starts=new HashSet<Integer>();int pc=0;
                for(var i:instructions){starts.add(pc);pc+=i.getCodeUnits();}
                pc=0;for(var i:instructions){if(i instanceof OffsetInstruction branch)check(starts.contains(pc+branch.getCodeOffset()),"legacy branch reaches an instruction boundary");pc+=i.getCodeUnits();}
            }
        }}
        check(legacyHooks==1,"one required legacy image destination hook");
    }

    public static void main(String[] args) throws Exception {
        var before = read(args[0]); var after = read(args[1]);
        if (args.length > 3 && args[3].equals("--storage-only")) {
            storage(before, after);
            System.out.println("PASS native image storage hooks, arguments, callbacks and branch boundaries");
            return;
        }
        String version = args[2];
        boolean newest = version.equals("14.47.0");
        boolean flat = newest || version.equals("14.46.0");
        boolean modern = version.equals("14.45.0");
        check(flat || modern || version.equals("14.44.0"), "unsupported QuickSave fixture: " + version);
        String pin = newest ? "Lrxw;" : flat ? "Lihw;" : modern ? "Lcom/pinterest/api/model/uu;" : "Lcom/pinterest/api/model/pe;";
        String binder = newest ? "Lmmy;" : flat ? "Lq5y;" : modern ? "Leg1/e1;" : "Lmd1/a1;";
        String config = newest ? "Lhtx;" : flat ? "Lmcx;" : modern ? "Lia3/s0;" : "Le33/u0;";
        if (flat) {
            checkFlatApi(before, pin, newest);
        } else {
            checkLegacyApi(before, modern, pin);
        }
        String split = "Lcom/pinterest/gestalt/splitButton/view/GestaltSplitButton;";
        field(before,binder,"b","Lcom/pinterest/gestalt/button/view/GestaltButton;"); field(before,binder,"f",split);
        method(before,split,newest?"E1":flat?"B1":modern?"x1":"w1","[]");
        method(before,"Lcom/pinterest/gestalt/button/view/GestaltButton;","c","[Landroid/view/View$OnClickListener;]");
        String item = "Lcom/pinterest/ui/menu/ContextMenuItemView;";
        field(before,item,"j","I"); method(before,item,modern?"i":"h","[I]"); method(before,item,modern?"g":"f","[I]");

        checkBinding(after, binder, "b", "[I, "+pin+"]", "bindButton", 3);
        checkBinding(after, "Lcom/pinterest/activity/pin/view/modules/PinCloseupBaseModule;",
                "updatePin", "["+pin+"]", "bindModule", 2);
        checkBinding(after, "Lcom/pinterest/ui/menu/ContextMenuView;", flat?"m":"n",
                newest?"[Lua90;, Lesu;]":flat?"[Lbp80;, Lgcx;]":null, "bindRadial", flat?3:2);
        var saved=code(method(after,config,"<init>",null));
        int gate=-1; for(int n=0;n<saved.size();n++) if(ref(saved.get(n)).startsWith(EXT+"SavedPinMenu;->canRepin"))gate=n;
        check(gate>=0&&saved.get(gate-1).getOpcode()==Opcode.IGET_BOOLEAN&&saved.get(gate+1).getOpcode()==Opcode.MOVE_RESULT&&saved.get(gate+2).getOpcode()==Opcode.IPUT_BOOLEAN,"saved menu branch-free capability transformation");
        storage(before, after);
        int accountMethods = unchangedAccountMethods(before, after, flat, newest);
        System.out.println("PASS "+version+": QuickSave runtime symbols and hook arguments, saved menu, native image writer, and "+accountMethods+" unchanged native account methods");
    }

    static void checkBinding(Map<String,ClassDef> after, String owner, String name, String parameters,
            String hook, int count) {
        var method = method(after, owner, name, parameters);
        var calls = code(method).stream().filter(i -> ref(i).startsWith(EXT+"QuickSave;->"+hook)).toList();
        check(!calls.isEmpty(), "required QuickSave hook " + hook);
        int inputWords = method.getParameterTypes().size() + 1;
        for (var call : calls) {
            var range = (RegisterRangeInstruction) call;
            check(range.getRegisterCount() == count
                    && range.getStartRegister() == method.getImplementation().getRegisterCount() - inputWords,
                    "QuickSave arguments " + hook);
        }
    }

    static void checkFlatApi(Map<String,ClassDef> before, String pin, boolean newest) {
        if (newest) {
            checkLatestApi(before, pin);
            return;
        }
        method(before,"Lzo6;","m","[]");
        method(before,"Lcom/pinterest/ReleaseHiltApplication;","generatedComponent","[]");
        method(before,"Lddl;","generatedComponent","[]");
        field(before,"Ld8d;","v0","Lrq00;");
        field(before,"Ld8d;","v4","Lrq00;");
        var providerConsumer = code(method(before,"Lq6d;","a","[]"));
        check(providerConsumer.stream().anyMatch(i -> ref(i).equals("Ld8d;->v4:Lrq00;"))
                && providerConsumer.stream().anyMatch(i -> i.getOpcode() == Opcode.CHECK_CAST && ref(i).equals("Lcom/pinterest/repository/pin/PinService;")), "service provider is consumed as native PinService");
        method(before,"Lsq00;","get","[]");
        method(before,"Lpk;","d","[]");
        method(before,"Lo5d;","n","[]");
        method(before,"Llk8;","f","["+pin+", Ljava/lang/String;, Ljava/lang/String;, Ljava/util/HashMap;]");
        field(before,"Lgcx;","b","Ljava/lang/Object;");
        check(code(method(before,"Lgcx;","V","[]")).stream().anyMatch(i -> ref(i).equals("Lgcx;->b:Ljava/lang/Object;")),
                "native radial action reads the same callback field");
        field(before,"Lkotlin/coroutines/g;","a",null);
        field(before,"Lt2c;","COROUTINE_SUSPENDED","Lt2c;");
        checkPinService(before,"Lpkb;");
        field(before,"Liit;","a","Ljava/lang/Object;");
        method(before,"Li02;","c","[]");
        for (String name : List.of("c","d","e")) method(before,"Lwkw;",name,"[]");
        for (String name : List.of("h","f")) method(before,"Lga30;",name,"[]");
    }

    static void checkLatestApi(Map<String,ClassDef> before, String pin) {
        method(before,"Lcqc;","q","[]");
        method(before,"Lcom/pinterest/ReleaseHiltApplication;","generatedComponent","[]");
        method(before,"Lerl;","generatedComponent","[]");
        field(before,"Lddd;","v0","Lp910;");
        field(before,"Lddd;","s4","Lp910;");
        var providerConsumer = code(method(before,"Lqbd;","a","[]"));
        check(providerConsumer.stream().anyMatch(i -> ref(i).equals("Lddd;->s4:Lp910;"))
                && providerConsumer.stream().anyMatch(i -> i.getOpcode() == Opcode.CHECK_CAST && ref(i).equals("Lcom/pinterest/repository/pin/PinService;")), "service provider is consumed as native PinService");
        method(before,"Lq910;","get","[]");
        method(before,"Lqk;","d","[]");
        method(before,"Load;","n","[]");
        method(before,"Lin8;","e","["+pin+", Ljava/lang/String;, Ljava/lang/String;, Ljava/util/HashMap;]");
        field(before,"Lesu;","b","Ljava/lang/Object;");
        check(code(method(before,"Lesu;","K1","[]")).stream().anyMatch(i -> ref(i).equals("Lesu;->b:Ljava/lang/Object;")),
                "native radial callback reads the selected Pin field");
        field(before,"Lkotlin/coroutines/g;","a",null);
        field(before,"Ln7c;","COROUTINE_SUSPENDED","Ln7c;");
        checkPinService(before,"Lcpb;");
        check(before.get("Lzwt;").getSuperclass().equals("Lcom/pinterest/api/adapter/coroutine/NetworkResponse;"), "native successful network response");
        field(before,"Lzwt;","a","Ljava/lang/Object;");
        method(before,"Ld02;","c","[]");
        for (String name : List.of("c","d","e")) method(before,"Lj1x;",name,"[]");
        for (String name : List.of("h","f")) method(before,"Lmt30;",name,"[]");
    }

    static void checkLegacyApi(Map<String,ClassDef> before, boolean modern, String pin) {
        String component = modern?"Lhs/vb;":"Lhs/wb;";
        field(before,component,modern?"n4":"h4",null);
        method(before,modern?"Luf3/a;":"Lm83/a;","get","[]");
        method(before,modern?"Lhd/s;":"Lw72/u;",modern?"o":"s","[Landroid/content/Context;, Ljava/lang/Class;]");
        method(before,"Lcom/bumptech/glide/c;",modern?"j":"o","[]");
        method(before,modern?"Lpd/g;":"Lyb/a0;",modern?"A":"B","[Ljava/lang/Class;, Ljava/lang/Object;]");
        method(before,modern?"Lhs/f9;":"Lhs/g9;",modern?"r7":"n7","[]");
        method(before,modern?"Lf31/d;":"Lc11/d;","f","["+pin+", Ljava/lang/String;, Ljava/lang/String;, Ljava/util/HashMap;]");
        method(before,modern?"Lcom/bumptech/glide/c;":"Lyb/a0;",modern?"n":"C","[]");
        method(before,modern?"Lce0/d;":"Lqd0/d;","d","[]");
        field(before,"Lkotlin/coroutines/g;","a",null);field(before,modern?"Lag3/a;":"Ls83/a;","COROUTINE_SUSPENDED",null);
        checkPinService(before,modern?"Lzf3/a;":"Lr83/a;");
        field(before,modern?"Lj70/b;":"Ly60/b;","a",null);
        method(before,modern?"Lvf2/a;":"Lla2/a;","c","[]");
        for(String n:List.of("c","d","e"))method(before,modern?"Ldw2/b;":"Lnp2/b;",n,"[]");
        for(String n:List.of("h","f"))method(before,modern?"Ldw2/k;":"Lnp2/l;",n,"[]");
    }

    static void checkPinService(Map<String,ClassDef> before, String continuation) {
        method(before,continuation,"getContext","[]"); method(before,continuation,"resumeWith","[Ljava/lang/Object;]");
        method(before,"Lcom/pinterest/repository/pin/PinService;","getPinBoards","[Ljava/lang/String;, Z, "+continuation+"]");
        method(before,"Lcom/pinterest/repository/pin/PinService;","reconcilePinBoards","[Ljava/lang/String;, Ljava/lang/String;, Ljava/lang/String;, Ljava/lang/Boolean;, Ljava/lang/String;, "+continuation+"]");
    }

    static int unchangedAccountMethods(Map<String,ClassDef> before, Map<String,ClassDef> after, boolean flat, boolean newest) {
        // The flattened release has no package grouping. Use the policy owner and the account reader.
        var owners=new HashSet<String>();
        for(var type:before.values())for(var m:type.getMethods())if(m.getReturnType().equals("Z") && m.getParameterTypes().isEmpty() && code(m).stream().anyMatch(i->i instanceof ReferenceInstruction r && r.getReference() instanceof StringReference text && text.getString().equals("android_identity_account_switch_suspend")))owners.add(flat ? type.getType() : type.getType().substring(0,type.getType().lastIndexOf('/')+1));
        check(owners.size()==1,"unique native account switch policy anchor");int accountMethods=0;
        if (flat) owners.add(newest ? "Lqk;" : "Lpk;");
        for(var type:before.values())if(flat ? owners.contains(type.getType()) : owners.stream().anyMatch(type.getType()::startsWith))for(var m:type.getMethods()) {
            same(m,method(after,type.getType(),m.getName(),m.getParameterTypes().toString()));accountMethods++;
        }
        return accountMethods;
    }
}
