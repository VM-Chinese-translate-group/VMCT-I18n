import java.nio.file.*;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

public class Patch {
    static final String TARGET = "com/bawnorton/super_early/StartupScreenRenderer";
    static final String HELPER = "com/bawnorton/super_early/VmctLabels";
    static final String FONT = "net/minecraftforge/fml/earlydisplay/SimpleFont";

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        ClassReader reader = new ClassReader(Files.readAllBytes(file));
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(ASM9, writer) {
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                MethodVisitor output = super.visitMethod(access, name, desc, sig, ex);
                if (name.equals("render")) return new MethodVisitor(ASM9, output) {
                    public void visitMethodInsn(int op, String owner, String method, String d, boolean itf) {
                        // The timer's right alignment is calculated before calling label.
                        if (owner.equals(FONT) && method.equals("stringWidth"))
                            super.visitMethodInsn(INVOKESTATIC, HELPER, "width", "(L"+FONT+";Ljava/lang/String;)I", false);
                        else super.visitMethodInsn(op, owner, method, d, itf);
                    }
                };
                if (!name.equals("label")) return output;
                return new MethodVisitor(ASM9, output) {
                    public void visitCode() {
                        super.visitCode();
                        for (int i = 1; i <= 5; i++) visitVarInsn(i == 3 || i == 4 ? ILOAD : ALOAD, i);
                        visitVarInsn(ALOAD, 0);
                        visitVarInsn(ILOAD, 6);
                        visitMethodInsn(INVOKEVIRTUAL, TARGET, "faded", "(I)I", false);
                        visitVarInsn(ILOAD, 7);
                        visitMethodInsn(INVOKESTATIC, HELPER, "draw", desc.replace(")V", ")Z"), false);
                        Label fallback = new Label();
                        visitJumpInsn(IFEQ, fallback);
                        visitInsn(RETURN);
                        visitLabel(fallback);
                        visitFrame(F_SAME, 0, null, 0, null);
                    }
                };
            }
        }, 0);
        Files.write(file, writer.toByteArray());
    }
}
