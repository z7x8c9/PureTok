import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import com.android.tools.smali.dexlib2.rewriter.ClassDefRewriter;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.InstructionRewriter;
import com.android.tools.smali.dexlib2.rewriter.MethodRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * In-memory batch DEX rewriter powered by dexlib2.
 * Handles both call-site rewrites and method-body hooks (FlagsGuard, PollCell,
 * AwemeSharePackage, GoogleAuth, SsHttpCall) without disk baksmali/smali passes.
 */
public final class FastDexRewriter {

    private static final String CLS_GOOGLE_AUTH = "Lcom/bytedance/lobby/google/GoogleAuth;";
    private static final String CLS_POLL_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/PollCell;";
    private static final String CLS_SHARE_PKG = "Lcom/ss/android/ugc/aweme/share/improve/pkg/AwemeSharePackage;";
    private static final String CLS_SS_HTTP_CALL = "Lcom/bytedance/retrofit2/SsHttpCall;";
    private static final String CLS_SETTINGS_ROW = "LX/1KY1;";
    private static final String CLS_SETTINGS_GROUP = "LX/1KYH;";

    private static final ImmutableMethodReference REF_CHECK_BOOL = mref("Lapp/puretok/core/FlagsGuard;", "checkBool", "Ljava/lang/String;", "Ljava/lang/Boolean;");
    private static final ImmutableMethodReference REF_CHECK_INT = mref("Lapp/puretok/core/FlagsGuard;", "checkInt", "Ljava/lang/String;", "Ljava/lang/Integer;");
    private static final ImmutableMethodReference REF_CHECK_LONG = mref("Lapp/puretok/core/FlagsGuard;", "checkLong", "Ljava/lang/String;", "Ljava/lang/Long;");
    private static final ImmutableMethodReference REF_CHECK_FLOAT = mref("Lapp/puretok/core/FlagsGuard;", "checkFloat", "Ljava/lang/String;", "Ljava/lang/Float;");
    private static final ImmutableMethodReference REF_CHECK_DOUBLE = mref("Lapp/puretok/core/FlagsGuard;", "checkDouble", "Ljava/lang/String;", "Ljava/lang/Double;");
    private static final ImmutableMethodReference REF_CHECK_STRING = mref("Lapp/puretok/core/FlagsGuard;", "checkString", "Ljava/lang/String;", "Ljava/lang/String;");
    private static final ImmutableMethodReference REF_CHECK_OBJECT = mref("Lapp/puretok/core/FlagsGuard;", "checkObject", "Ljava/lang/String;Ljava/lang/Class;", "Ljava/lang/Object;");
    private static final ImmutableMethodReference REF_POLL_PEEK = mref("Lapp/puretok/core/FlagsGuard;", "pollOptionPeek", "Lcom/ss/android/ugc/aweme/comment/model/PollInfo;", "Ljava/lang/Integer;");
    private static final ImmutableMethodReference REF_SHARE_PKG = mref("Lapp/puretok/core/ShareGuard;", "onSharePackage", "Ljava/lang/Object;", "V");
    private static final ImmutableMethodReference REF_NET_RETROFIT = mref("Lapp/puretok/core/NetGuard;", "checkRetrofitCall", "Ljava/lang/Object;", "V");
    private static final ImmutableMethodReference REF_SETTINGS_TITLE = mref("Lapp/puretok/core/PureSettingsRow;", "title", "", "Ljava/lang/String;");
    private static final ImmutableMethodReference REF_SETTINGS_CLICK = mref("Lapp/puretok/core/PureSettingsRow;", "onClick", "Landroid/content/Context;", "Ljava/lang/Object;");
    private static final ImmutableMethodReference REF_SETTINGS_AGAIN = mref("Lapp/puretok/core/PureSettingsRow;", "again", "Ljava/lang/Object;ZZI", "Ljava/lang/Object;");
    private static final ImmutableMethodReference REF_SETTINGS_DRAW = mref("Lapp/puretok/core/PureSettingsRow;", "draw", "ZZLjava/lang/Object;Ljava/lang/Object;", "Z");
    private static final ImmutableTypeReference TYPE_FN0 = new ImmutableTypeReference("Lkotlin/jvm/functions/Function0;");
    private static final ImmutableTypeReference TYPE_FN2 = new ImmutableTypeReference("Lkotlin/jvm/functions/Function2;");

    private static final ImmutableMethodReference REF_UNWRAP_Z = mref("Ljava/lang/Boolean;", "booleanValue", "", "Z");
    private static final ImmutableMethodReference REF_UNWRAP_I = mref("Ljava/lang/Integer;", "intValue", "", "I");
    private static final ImmutableMethodReference REF_UNWRAP_J = mref("Ljava/lang/Long;", "longValue", "", "J");
    private static final ImmutableMethodReference REF_UNWRAP_F = mref("Ljava/lang/Float;", "floatValue", "", "F");
    private static final ImmutableMethodReference REF_UNWRAP_D = mref("Ljava/lang/Double;", "doubleValue", "", "D");

    private static final ImmutableFieldReference FIELD_USER_POLL_OPTION = new ImmutableFieldReference(
            "Lcom/ss/android/ugc/aweme/comment/model/PollInfo;",
            "userPollOption",
            "Ljava/lang/Integer;"
    );

    private static final class Rule {
        final boolean origStatic;
        final ImmutableMethodReference target;

        Rule(boolean origStatic, ImmutableMethodReference target) {
            this.origStatic = origStatic;
            this.target = target;
        }
    }

    private static final class AbSpec {
        final int keyParamRegOffset;
        final String kind;
        final int clsParamRegOffset; // -1 if null class

        AbSpec(int keyParamRegOffset, String kind, int clsParamRegOffset) {
            this.keyParamRegOffset = keyParamRegOffset;
            this.kind = kind;
            this.clsParamRegOffset = clsParamRegOffset;
        }
    }

    private static ImmutableMethodReference mref(String cls, String name, String params, String ret) {
        return new ImmutableMethodReference(cls, name, parseTypes(params), ret);
    }

    private static List<String> parseTypes(String paramsDesc) {
        List<String> out = new ArrayList<String>();
        int i = 0;
        int n = paramsDesc.length();
        while (i < n) {
            int start = i;
            while (i < n && paramsDesc.charAt(i) == '[') i++;
            char c = paramsDesc.charAt(i++);
            if (c == 'L') {
                int semi = paramsDesc.indexOf(';', i);
                i = semi + 1;
            }
            out.add(paramsDesc.substring(start, i));
        }
        return out;
    }

    private static String methodSig(MethodReference mr) {
        StringBuilder sb = new StringBuilder();
        sb.append(mr.getName()).append('(');
        for (CharSequence p : mr.getParameterTypes()) sb.append(p);
        sb.append(')').append(mr.getReturnType());
        return sb.toString();
    }

    private static String methodKey(MethodReference mr) {
        return mr.getDefiningClass() + "->" + methodSig(mr);
    }

    private static int countParamRegisters(Method m) {
        int cnt = (m.getAccessFlags() & AccessFlags.STATIC.getValue()) != 0 ? 0 : 1;
        for (CharSequence t : m.getParameterTypes()) {
            char c = t.charAt(0);
            cnt += (c == 'J' || c == 'D') ? 2 : 1;
        }
        return cnt;
    }

    private static boolean hasCallTo(MethodImplementation impl, String owner, String name) {
        for (Instruction insn : impl.getInstructions()) {
            if (insn instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) insn).getReference();
                if (ref instanceof MethodReference) {
                    MethodReference mr = (MethodReference) ref;
                    if (owner.equals(mr.getDefiningClass()) && name.equals(mr.getName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static BuilderInstruction invokeStatic1(int reg, ImmutableMethodReference target) {
        if (reg <= 15) {
            return new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, reg, 0, 0, 0, 0, target);
        }
        return new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, reg, 1, target);
    }

    private static Method withImpl(Method m, MethodImplementation impl) {
        return new ImmutableMethod(
                m.getDefiningClass(),
                m.getName(),
                m.getParameters(),
                m.getReturnType(),
                m.getAccessFlags(),
                m.getAnnotations(),
                m.getHiddenApiRestrictions(),
                impl
        );
    }

    private static Method patchAbMethod(Method m, AbSpec spec, int[] count) {
        MethodImplementation impl = m.getImplementation();
        if (impl == null || hasCallTo(impl, "Lapp/puretok/core/FlagsGuard;", nullCheckName(spec.kind))) {
            return m;
        }
        int totalRegs = impl.getRegisterCount();
        int paramRegs = countParamRegisters(m);
        int baseParam = totalRegs - paramRegs;
        if (baseParam < 1) {
            throw new IllegalStateException("AB method has 0 locals for v0: " + methodKey(m));
        }

        int keyReg = baseParam + spec.keyParamRegOffset;
        MutableMethodImplementation mImpl = new MutableMethodImplementation(impl);
        Label origLabel = mImpl.newLabelForIndex(0);
        List<BuilderInstruction> prefix = new ArrayList<BuilderInstruction>(6);

        if ("O".equals(spec.kind)) {
            int clsReg = spec.clsParamRegOffset >= 0 ? (baseParam + spec.clsParamRegOffset) : 0;
            if (spec.clsParamRegOffset < 0) {
                prefix.add(new BuilderInstruction11n(Opcode.CONST_4, 0, 0));
            }
            if (keyReg <= 15 && clsReg <= 15) {
                prefix.add(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, keyReg, clsReg, 0, 0, 0, REF_CHECK_OBJECT));
            } else {
                throw new IllegalStateException("Object AB parameter register > 15 in " + methodKey(m));
            }
            prefix.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
            prefix.add(new BuilderInstruction21t(Opcode.IF_EQZ, 0, origLabel));
            prefix.add(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
        } else if ("S".equals(spec.kind)) {
            prefix.add(invokeStatic1(keyReg, REF_CHECK_STRING));
            prefix.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
            prefix.add(new BuilderInstruction21t(Opcode.IF_EQZ, 0, origLabel));
            prefix.add(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
        } else {
            ImmutableMethodReference checkRef;
            ImmutableMethodReference unwrapRef;
            Opcode moveRes;
            Opcode retOp;
            switch (spec.kind.charAt(0)) {
                case 'Z':
                    checkRef = REF_CHECK_BOOL;
                    unwrapRef = REF_UNWRAP_Z;
                    moveRes = Opcode.MOVE_RESULT;
                    retOp = Opcode.RETURN;
                    break;
                case 'I':
                    checkRef = REF_CHECK_INT;
                    unwrapRef = REF_UNWRAP_I;
                    moveRes = Opcode.MOVE_RESULT;
                    retOp = Opcode.RETURN;
                    break;
                case 'J':
                    checkRef = REF_CHECK_LONG;
                    unwrapRef = REF_UNWRAP_J;
                    moveRes = Opcode.MOVE_RESULT_WIDE;
                    retOp = Opcode.RETURN_WIDE;
                    break;
                case 'F':
                    checkRef = REF_CHECK_FLOAT;
                    unwrapRef = REF_UNWRAP_F;
                    moveRes = Opcode.MOVE_RESULT;
                    retOp = Opcode.RETURN;
                    break;
                case 'D':
                    checkRef = REF_CHECK_DOUBLE;
                    unwrapRef = REF_UNWRAP_D;
                    moveRes = Opcode.MOVE_RESULT_WIDE;
                    retOp = Opcode.RETURN_WIDE;
                    break;
                default:
                    return m;
            }
            prefix.add(invokeStatic1(keyReg, checkRef));
            prefix.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
            prefix.add(new BuilderInstruction21t(Opcode.IF_EQZ, 0, origLabel));
            prefix.add(new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0, unwrapRef));
            prefix.add(new BuilderInstruction11x(moveRes, 0));
            prefix.add(new BuilderInstruction11x(retOp, 0));
        }

        for (int i = 0; i < prefix.size(); i++) {
            mImpl.addInstruction(i, prefix.get(i));
        }
        count[0]++;
        return withImpl(m, mImpl);
    }

    private static String nullCheckName(String kind) {
        switch (kind.charAt(0)) {
            case 'Z': return "checkBool";
            case 'I': return "checkInt";
            case 'J': return "checkLong";
            case 'F': return "checkFloat";
            case 'D': return "checkDouble";
            case 'S': return "checkString";
            default: return "checkObject";
        }
    }

    private static Method patchGoogleAuth(Method m, int[] count) {
        if (!"isAvailable()Z".equals(methodSig(m)) || m.getImplementation() == null) return m;
        MutableMethodImplementation mImpl = new MutableMethodImplementation(1);
        mImpl.addInstruction(new BuilderInstruction11n(Opcode.CONST_4, 0, 0));
        mImpl.addInstruction(new BuilderInstruction11x(Opcode.RETURN, 0));
        count[0]++;
        return withImpl(m, mImpl);
    }

    private static Method patchPollCell(Method m, int[] count) {
        String sig = methodSig(m);
        if (!"B6(Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)I".equals(sig)
                && !"C6(Lcom/ss/android/ugc/aweme/comment/model/PollInfo;)Z".equals(sig)) {
            return m;
        }
        MethodImplementation impl = m.getImplementation();
        if (impl == null) return m;
        MutableMethodImplementation mImpl = new MutableMethodImplementation(impl);
        boolean changed = false;
        List<BuilderInstruction> insns = mImpl.getInstructions();
        for (int i = 0; i < insns.size(); i++) {
            BuilderInstruction insn = insns.get(i);
            if (insn.getOpcode() == Opcode.IGET_OBJECT && insn instanceof TwoRegisterInstruction && insn instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) insn).getReference();
                if (ref instanceof FieldReference && FIELD_USER_POLL_OPTION.equals(ImmutableFieldReference.of((FieldReference) ref))) {
                    TwoRegisterInstruction tri = (TwoRegisterInstruction) insn;
                    int dst = tri.getRegisterA();
                    int obj = tri.getRegisterB();
                    mImpl.replaceInstruction(i, invokeStatic1(obj, REF_POLL_PEEK));
                    mImpl.addInstruction(i + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, dst));
                    i++;
                    count[0]++;
                    changed = true;
                }
            }
        }
        return changed ? withImpl(m, mImpl) : m;
    }

    private static Method patchSharePackage(Method m, int[] count) {
        if (!"<init>".equals(m.getName())) return m;
        MethodImplementation impl = m.getImplementation();
        if (impl == null || hasCallTo(impl, "Lapp/puretok/core/ShareGuard;", "onSharePackage")) return m;
        int p0Reg = impl.getRegisterCount() - countParamRegisters(m);
        MutableMethodImplementation mImpl = new MutableMethodImplementation(impl);
        boolean changed = false;
        List<BuilderInstruction> insns = mImpl.getInstructions();
        for (int i = 0; i < insns.size(); i++) {
            if (insns.get(i).getOpcode() == Opcode.RETURN_VOID) {
                // Keep any jump label attached to index i pointing at our call before return-void
                mImpl.replaceInstruction(i, invokeStatic1(p0Reg, REF_SHARE_PKG));
                mImpl.addInstruction(i + 1, new BuilderInstruction10x(Opcode.RETURN_VOID));
                i++;
                count[0]++;
                changed = true;
            }
        }
        return changed ? withImpl(m, mImpl) : m;
    }

    private static Method patchSsHttpCall(Method m, int[] count) {
        if (!"getResponseWithInterceptorChain".equals(m.getName()) || !m.getParameterTypes().isEmpty()) {
            return m;
        }
        MethodImplementation impl = m.getImplementation();
        if (impl == null || hasCallTo(impl, "Lapp/puretok/core/NetGuard;", "checkRetrofitCall")) return m;
        int p0Reg = impl.getRegisterCount() - countParamRegisters(m);
        MutableMethodImplementation mImpl = new MutableMethodImplementation(impl);
        mImpl.addInstruction(0, invokeStatic1(p0Reg, REF_NET_RETROFIT));
        count[0]++;
        return withImpl(m, mImpl);
    }

    private static Method buildPureSettingsCellMethod(Method orig, int[] count) {
        if (!"LIZ(LX/0pIb;ZZLX/009E;I)V".equals(methodSig(orig)) || orig.getImplementation() == null) {
            return null;
        }
        MutableMethodImplementation mImpl = new MutableMethodImplementation(orig.getImplementation());
        List<BuilderInstruction> insns = mImpl.getInstructions();
        int titled = 0, clicked = 0, again = 0;

        for (int i = 0; i < insns.size(); i++) {
            BuilderInstruction insn = insns.get(i);
            Opcode op = insn.getOpcode();
            if (op == Opcode.INVOKE_STATIC && insn instanceof Instruction35c && insn instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) insn).getReference();
                if ("LX/01FE;->LIZIZ(ILX/009E;)Ljava/lang/String;".equals(ref.toString())) {
                    int strIdReg = ((Instruction35c) insn).getRegisterC();
                    if (i > 0 && insns.get(i - 1) instanceof OneRegisterInstruction
                            && insns.get(i - 1).getOpcode() == Opcode.CONST
                            && ((OneRegisterInstruction) insns.get(i - 1)).getRegisterA() == strIdReg) {
                        mImpl.replaceInstruction(i - 1, new BuilderInstruction10x(Opcode.NOP));
                    }
                    mImpl.replaceInstruction(i, new BuilderInstruction35c(
                            Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, REF_SETTINGS_TITLE));
                    titled++;
                }
            } else if (op == Opcode.INVOKE_DIRECT && insn instanceof Instruction35c && insn instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) insn).getReference();
                if ("Lkotlin/jvm/internal/AwS449S0200000_24_I1;-><init>(LX/0pIb;Landroid/content/Context;I)V".equals(ref.toString())) {
                    Instruction35c i35 = (Instruction35c) insn;
                    int dstReg = i35.getRegisterC();
                    int ctxReg = i35.getRegisterE();
                    for (int j = i - 1; j >= Math.max(0, i - 6); j--) {
                        BuilderInstruction prev = insns.get(j);
                        if (prev.getOpcode() == Opcode.NEW_INSTANCE
                                && prev instanceof OneRegisterInstruction
                                && ((OneRegisterInstruction) prev).getRegisterA() == dstReg) {
                            mImpl.replaceInstruction(j, new BuilderInstruction10x(Opcode.NOP));
                            break;
                        }
                    }
                    mImpl.replaceInstruction(i, invokeStatic1(ctxReg, REF_SETTINGS_CLICK));
                    mImpl.addInstruction(i + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, dstReg));
                    mImpl.addInstruction(i + 2, new BuilderInstruction21c(Opcode.CHECK_CAST, dstReg, TYPE_FN0));
                    i += 2;
                    clicked++;
                }
            } else if (op == Opcode.INVOKE_DIRECT_RANGE && insn instanceof Instruction3rc && insn instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) insn).getReference();
                if ("Lkotlin/jvm/internal/AwS1S0121000_37_I1;-><init>(LX/0pIb;ZZII)V".equals(ref.toString())) {
                    Instruction3rc i3r = (Instruction3rc) insn;
                    int startReg = i3r.getStartRegister();
                    int dstReg = startReg;
                    for (int j = i - 1; j >= Math.max(0, i - 8); j--) {
                        BuilderInstruction prev = insns.get(j);
                        if (prev.getOpcode() == Opcode.NEW_INSTANCE && prev instanceof OneRegisterInstruction) {
                            dstReg = ((OneRegisterInstruction) prev).getRegisterA();
                            mImpl.replaceInstruction(j, dstReg < 16
                                    ? new BuilderInstruction11n(Opcode.CONST_4, dstReg, 0)
                                    : new BuilderInstruction21s(Opcode.CONST_16, dstReg, 0));
                            break;
                        }
                    }
                    mImpl.replaceInstruction(i, new BuilderInstruction3rc(
                            Opcode.INVOKE_STATIC_RANGE, startReg + 1, 4, REF_SETTINGS_AGAIN));
                    mImpl.addInstruction(i + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, dstReg));
                    mImpl.addInstruction(i + 2, new BuilderInstruction21c(Opcode.CHECK_CAST, dstReg, TYPE_FN2));
                    i += 2;
                    again++;
                }
            }
        }
        if (titled != 1 || clicked != 1 || again != 1) {
            return null;
        }
        count[0]++;
        return new ImmutableMethod(
                orig.getDefiningClass(),
                "puretok",
                orig.getParameters(),
                orig.getReturnType(),
                orig.getAccessFlags(),
                orig.getAnnotations(),
                orig.getHiddenApiRestrictions(),
                mImpl
        );
    }

    private static Method patchSettingsGroup(Method m, int[] count) {
        String sig = methodSig(m);
        if (!"LJIIIZ(LX/1S9o;ZZLX/009E;I)V".equals(sig)
                && !"LIZLLL(LX/1S9n;ZZLjava/lang/String;LX/009E;II)V".equals(sig)) return m;
        MethodImplementation impl = m.getImplementation();
        if (impl == null || hasCallTo(impl, "Lapp/puretok/core/PureSettingsRow;", "draw")) return m;
        MutableMethodImplementation mImpl = new MutableMethodImplementation(impl);
        List<BuilderInstruction> insns = mImpl.getInstructions();
        for (int i = 0; i < insns.size(); i++) {
            BuilderInstruction insn = insns.get(i);
            if (insn.getOpcode() == Opcode.INVOKE_STATIC_RANGE
                    && insn instanceof Instruction3rc
                    && insn instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) insn).getReference();
                if ("LX/1KYO;->LIZIZ(ZZLcom/ss/android/ugc/aweme/setting/ui/rvmpcompose/group/content/cell/ContentPreferenceVM;LX/009E;II)V".equals(ref.toString())) {
                    Instruction3rc i3r = (Instruction3rc) insn;
                    int firstReg = i3r.getStartRegister();
                    mImpl.replaceInstruction(i, new BuilderInstruction3rc(
                            Opcode.INVOKE_STATIC_RANGE, firstReg, 4, REF_SETTINGS_DRAW));
                    mImpl.addInstruction(i + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT, firstReg));
                    mImpl.addInstruction(i + 2, new BuilderInstruction3rc(
                            Opcode.INVOKE_STATIC_RANGE, i3r.getStartRegister(), i3r.getRegisterCount(), ref));
                    count[0]++;
                    return withImpl(m, mImpl);
                }
            }
        }
        return m;
    }

    private static boolean isInvokeStaticOpcode(Opcode op) {
        return op == Opcode.INVOKE_STATIC || op == Opcode.INVOKE_STATIC_RANGE;
    }

    private static boolean isInvokeOpcode(Opcode op) {
        switch (op) {
            case INVOKE_VIRTUAL:
            case INVOKE_SUPER:
            case INVOKE_DIRECT:
            case INVOKE_STATIC:
            case INVOKE_INTERFACE:
            case INVOKE_VIRTUAL_RANGE:
            case INVOKE_SUPER_RANGE:
            case INVOKE_DIRECT_RANGE:
            case INVOKE_STATIC_RANGE:
            case INVOKE_INTERFACE_RANGE:
                return true;
            default:
                return false;
        }
    }

    private static int rewriteOne(
            File inFile,
            File outFile,
            int api,
            final Map<String, Rule> rules,
            final Set<String> skipClasses,
            final Set<String> specialClasses,
            final Map<String, Map<String, AbSpec>> abRules
    ) throws Exception {
        final int[] count = new int[1];
        final Map<String, Method> specialMemo = new HashMap<String, Method>();

        Opcodes opcodes = Opcodes.forApi(api);
        DexFile dex = DexFileFactory.loadDexFile(inFile, opcodes);

        DexRewriter rewriter = new DexRewriter(new RewriterModule() {
            @Override
            public Rewriter<ClassDef> getClassDefRewriter(final Rewriters rewriters) {
                final Rewriter<ClassDef> base = new ClassDefRewriter(rewriters);
                return new Rewriter<ClassDef>() {
                    @Override
                    public ClassDef rewrite(ClassDef value) {
                        ClassDef out = base.rewrite(value);
                        if (!CLS_SETTINGS_ROW.equals(out.getType())) {
                            return out;
                        }
                        boolean hasPuretok = false;
                        Method origLIZ = null;
                        List<Method> methods = new ArrayList<Method>();
                        for (Method m : out.getMethods()) {
                            methods.add(m);
                            if ("puretok".equals(m.getName())) hasPuretok = true;
                            if ("LIZ(LX/0pIb;ZZLX/009E;I)V".equals(methodSig(m))) origLIZ = m;
                        }
                        if (!hasPuretok && origLIZ != null) {
                            Method cloned = buildPureSettingsCellMethod(origLIZ, count);
                            if (cloned != null) {
                                methods.add(cloned);
                                return new ImmutableClassDef(
                                        out.getType(),
                                        out.getAccessFlags(),
                                        out.getSuperclass(),
                                        out.getInterfaces(),
                                        out.getSourceFile(),
                                        out.getAnnotations(),
                                        out.getFields(),
                                        methods
                                );
                            }
                        }
                        return out;
                    }
                };
            }

            @Override
            public Rewriter<Method> getMethodRewriter(final Rewriters rewriters) {
                final Rewriter<Method> base = new MethodRewriter(rewriters);
                return new Rewriter<Method>() {
                    @Override
                    public Method rewrite(Method value) {
                        String cls = value.getDefiningClass();
                        if (skipClasses.contains(cls)) {
                            return value;
                        }
                        if (!specialClasses.contains(cls)) {
                            return base.rewrite(value);
                        }
                        String mk = methodKey(value);
                        Method cached = specialMemo.get(mk);
                        if (cached != null) return cached;

                        Method m = base.rewrite(value);
                        Method out = m;
                        Map<String, AbSpec> classAb = abRules.get(cls);
                        if (classAb != null) {
                            AbSpec spec = classAb.get(methodSig(m));
                            if (spec != null) out = patchAbMethod(m, spec, count);
                        } else if (CLS_GOOGLE_AUTH.equals(cls)) {
                            out = patchGoogleAuth(m, count);
                        } else if (CLS_POLL_CELL.equals(cls)) {
                            out = patchPollCell(m, count);
                        } else if (CLS_SHARE_PKG.equals(cls)) {
                            out = patchSharePackage(m, count);
                        } else if (CLS_SS_HTTP_CALL.equals(cls)) {
                            out = patchSsHttpCall(m, count);
                        } else if (CLS_SETTINGS_GROUP.equals(cls)) {
                            out = patchSettingsGroup(m, count);
                        }
                        specialMemo.put(mk, out);
                        return out;
                    }
                };
            }

            @Override
            public Rewriter<Instruction> getInstructionRewriter(final Rewriters rewriters) {
                final Rewriter<Instruction> base = new InstructionRewriter(rewriters);
                return new Rewriter<Instruction>() {
                    @Override
                    public Instruction rewrite(Instruction insn) {
                        Opcode op = insn.getOpcode();
                        if (!isInvokeOpcode(op) || !(insn instanceof ReferenceInstruction)) {
                            return base.rewrite(insn);
                        }
                        Reference ref = ((ReferenceInstruction) insn).getReference();
                        if (!(ref instanceof MethodReference)) return base.rewrite(insn);
                        Rule r = rules.get(methodKey((MethodReference) ref));
                        if (r == null || isInvokeStaticOpcode(op) != r.origStatic) {
                            return base.rewrite(insn);
                        }
                        count[0]++;
                        if (insn instanceof Instruction35c) {
                            Instruction35c i35 = (Instruction35c) insn;
                            return new ImmutableInstruction35c(
                                    Opcode.INVOKE_STATIC,
                                    i35.getRegisterCount(),
                                    i35.getRegisterC(),
                                    i35.getRegisterD(),
                                    i35.getRegisterE(),
                                    i35.getRegisterF(),
                                    i35.getRegisterG(),
                                    r.target
                            );
                        } else if (insn instanceof Instruction3rc) {
                            Instruction3rc i3r = (Instruction3rc) insn;
                            return new ImmutableInstruction3rc(
                                    Opcode.INVOKE_STATIC_RANGE,
                                    i3r.getStartRegister(),
                                    i3r.getRegisterCount(),
                                    r.target
                            );
                        }
                        count[0]--;
                        return base.rewrite(insn);
                    }
                };
            }
        });

        DexFile outDex = rewriter.getDexFileRewriter().rewrite(dex);
        // DexRewriter is lazy: count[0] is incremented during DexPool.writeTo iteration
        DexPool.writeTo(outFile.getAbsolutePath(), outDex);
        if (count[0] == 0 && outFile.exists()) {
            outFile.delete();
        }
        return count[0];
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("Usage: FastDexRewriter <api> <rules.txt> <jobs.txt> [threads]");
            System.exit(2);
        }
        int api = Integer.parseInt(args[0]);
        File rulesFile = new File(args[1]);
        File jobsFile = new File(args[2]);
        int threads = args.length >= 4 ? Integer.parseInt(args[3]) : Math.max(2, Runtime.getRuntime().availableProcessors() / 2);

        final Map<String, Rule> rules = new HashMap<String, Rule>();
        final Set<String> skipClasses = new HashSet<String>();
        final Set<String> specialClasses = new HashSet<String>();
        final Map<String, Map<String, AbSpec>> abRules = new HashMap<String, Map<String, AbSpec>>();

        BufferedReader rr = new BufferedReader(new FileReader(rulesFile));
        try {
            String line;
            while ((line = rr.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\\|");
                if ("SKIP".equals(parts[0])) {
                    skipClasses.add(parts[1]);
                } else if ("SPECIAL".equals(parts[0])) {
                    specialClasses.add(parts[1]);
                } else if ("AB".equals(parts[0])) {
                    // AB|<cls>|<methodSig>|<keyParamOffset>|<kind>|<clsParamOffset>
                    String cls = parts[1];
                    specialClasses.add(cls);
                    Map<String, AbSpec> m = abRules.get(cls);
                    if (m == null) {
                        m = new HashMap<String, AbSpec>();
                        abRules.put(cls, m);
                    }
                    m.put(parts[2], new AbSpec(Integer.parseInt(parts[3]), parts[4], Integer.parseInt(parts[5])));
                } else if ("RULE".equals(parts[0])) {
                    boolean st = "1".equals(parts[2]);
                    ImmutableMethodReference dst = new ImmutableMethodReference(
                            parts[3], parts[4], parseTypes(parts[5]), parts[6]
                    );
                    rules.put(parts[1], new Rule(st, dst));
                }
            }
        } finally {
            rr.close();
        }

        List<String[]> jobs = new ArrayList<String[]>();
        BufferedReader jr = new BufferedReader(new FileReader(jobsFile));
        try {
            String line;
            while ((line = jr.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) jobs.add(line.split("\\|"));
            }
        } finally {
            jr.close();
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<String>> futs = new ArrayList<Future<String>>(jobs.size());
        for (final String[] job : jobs) {
            futs.add(pool.submit(new Callable<String>() {
                @Override
                public String call() throws Exception {
                    int cnt = rewriteOne(
                            new File(job[1]), new File(job[2]), api,
                            rules, skipClasses, specialClasses, abRules
                    );
                    return job[0] + "|" + cnt;
                }
            }));
        }
        try {
            for (Future<String> f : futs) {
                System.out.println(f.get());
            }
        } finally {
            pool.shutdown();
        }
    }
}
