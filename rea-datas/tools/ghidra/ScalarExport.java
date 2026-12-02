// Headless: label JNI natives from jnimap.py TSV, then decompile every function to <out>/<prog>.c
// and dump defined strings + external calls to <out>/<prog>.meta.txt
// Args: <tsv-path or "-"> <out-dir>
// @category Sony
import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.data.StringDataInstance;
import ghidra.program.model.lang.Register;
import ghidra.program.model.listing.Data;
import ghidra.program.model.listing.DataIterator;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.FunctionIterator;
import ghidra.program.model.symbol.SourceType;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.PrintWriter;
import java.math.BigInteger;

public class ScalarExport extends GhidraScript {
    @Override
    protected void run() throws Exception {
        String[] a = getScriptArgs();
        String tsv = a[0];
        File outDir = new File(a[1]);
        outDir.mkdirs();
        String prog = currentProgram.getName();
        long base = currentProgram.getImageBase().getOffset();   // ELF p_vaddr 0 -> Ghidra image base
        int labelled = 0;

        if (!tsv.equals("-")) {
            Register tmode = currentProgram.getRegister("TMode");
            try (BufferedReader r = new BufferedReader(new FileReader(tsv))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] c = line.split("\t");
                    if (c.length < 5 || !c[0].equals(prog)) continue;
                    long va = Long.decode(c[1]);
                    boolean thumb = c[2].equals("1");
                    Address ad = toAddr(base + va);
                    if (getInstructionAt(ad) == null) {   // only set mode where analysis left no code
                        if (tmode != null) {
                            try {
                                currentProgram.getProgramContext().setValue(tmode, ad, ad, thumb ? BigInteger.ONE : BigInteger.ZERO);
                            } catch (Exception e) { println("TMode conflict at " + ad + ": " + e.getMessage()); }
                        }
                        disassemble(ad);
                    }
                    Function f = getFunctionAt(ad);
                    if (f == null) f = createFunction(ad, null);
                    String name = "jni_" + c[3];
                    if (f != null) {
                        // overloaded natives share a name; keep them distinct
                        try { f.setName(name, SourceType.USER_DEFINED); }
                        catch (Exception e) { f.setName(name + "_" + Long.toHexString(va), SourceType.USER_DEFINED); }
                        f.setComment("JNI " + c[3] + " " + c[4]);
                        labelled++;
                    }
                }
            }
            analyzeChanges(currentProgram);
        }

        DecompInterface d = new DecompInterface();
        d.openProgram(currentProgram);
        int n = 0, fail = 0;
        try (PrintWriter w = new PrintWriter(new File(outDir, prog + ".c"), "UTF-8")) {
            FunctionIterator it = currentProgram.getFunctionManager().getFunctions(true);
            while (it.hasNext() && !monitor.isCancelled()) {
                Function f = it.next();
                if (f.isExternal() || f.isThunk()) continue;
                w.println("// ==== " + f.getEntryPoint() + " " + f.getName(true)
                        + (f.getComment() != null ? "  [" + f.getComment().replace('\n', ' ') + "]" : ""));
                DecompileResults res = d.decompileFunction(f, 60, monitor);
                if (res != null && res.decompileCompleted()) {
                    w.println(res.getDecompiledFunction().getC());
                    n++;
                } else {
                    w.println("// decompile failed: " + (res == null ? "null" : res.getErrorMessage()));
                    fail++;
                }
            }
        }
        d.dispose();

        try (PrintWriter w = new PrintWriter(new File(outDir, prog + ".meta.txt"), "UTF-8")) {
            w.println("image_base=0x" + Long.toHexString(base) + " jni_labelled=" + labelled
                    + " decompiled=" + n + " failed=" + fail);
            w.println("## strings");
            DataIterator di = currentProgram.getListing().getDefinedData(true);
            while (di.hasNext()) {
                Data dt = di.next();
                if (!dt.hasStringValue()) continue;
                String s = StringDataInstance.getStringDataInstance(dt).getStringValue();
                if (s != null && s.length() >= 3) w.println(dt.getAddress() + "\t" + s.replace("\n", "\\n"));
            }
            w.println("## external functions");
            FunctionIterator ex = currentProgram.getFunctionManager().getExternalFunctions();
            while (ex.hasNext()) w.println(ex.next().getName(true));
        }
        println("ScalarExport " + prog + " labelled=" + labelled + " decompiled=" + n + " failed=" + fail);
    }
}
