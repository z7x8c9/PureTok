import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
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
 * In-memory batch DEX call-site rewriter powered by dexlib2.
 */
public final class FastDexRewriter {

    private static final class Rule {
        final boolean origStatic;
        final ImmutableMethodReference target;

        Rule(boolean origStatic, ImmutableMethodReference target) {
            this.origStatic = origStatic;
            this.target = target;
        }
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

    private static String methodKey(MethodReference mr) {
        StringBuilder sb = new StringBuilder();
        sb.append(mr.getDefiningClass()).append("->").append(mr.getName()).append('(');
        for (CharSequence p : mr.getParameterTypes()) sb.append(p);
        sb.append(')').append(mr.getReturnType());
        return sb.toString();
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
            final Set<String> skipClasses
    ) throws Exception {
        final int[] count = new int[1];

        Opcodes opcodes = Opcodes.forApi(api);
        DexFile dex = DexFileFactory.loadDexFile(inFile, opcodes);

        DexRewriter rewriter = new DexRewriter(new RewriterModule() {
            @Override
            public Rewriter<Method> getMethodRewriter(final Rewriters rewriters) {
                final Rewriter<Method> base = new MethodRewriter(rewriters);
                return new Rewriter<Method>() {
                    @Override
                    public Method rewrite(Method value) {
                        if (skipClasses.contains(value.getDefiningClass())) {
                            return value;
                        }
                        return base.rewrite(value);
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
        BufferedReader rr = new BufferedReader(new FileReader(rulesFile));
        try {
            String line;
            while ((line = rr.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\\|");
                if ("SKIP".equals(parts[0])) {
                    skipClasses.add(parts[1]);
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
                    int cnt = rewriteOne(new File(job[1]), new File(job[2]), api, rules, skipClasses);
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
