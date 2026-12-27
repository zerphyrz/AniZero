package app.anizero.mac

import com.googlecode.d2j.DexLabel
import com.googlecode.d2j.Method
import com.googlecode.d2j.node.DexClassNode
import com.googlecode.d2j.node.DexCodeNode
import com.googlecode.d2j.node.DexFileNode
import com.googlecode.d2j.node.DexMethodNode
import com.googlecode.d2j.node.insn.BaseSwitchStmtNode
import com.googlecode.d2j.node.insn.DexLabelStmtNode
import com.googlecode.d2j.node.insn.JumpStmtNode
import com.googlecode.d2j.node.insn.MethodStmtNode
import com.googlecode.d2j.node.insn.Stmt0RNode
import com.googlecode.d2j.node.insn.Stmt2RNode
import com.googlecode.d2j.node.insn.TypeStmtNode
import com.googlecode.d2j.reader.BaseDexFileReader
import com.googlecode.d2j.reader.Op
import com.googlecode.d2j.visitors.DexFileVisitor

/**
 * Gives classes back the constructors that only called the one of their parent.
 *
 * Extensions are built without them: Android can call the constructor of the parent for a new object
 * of the class itself. Java can't, and the converter would make an object of the parent instead.
 */
class DexConstructors(private val reader: BaseDexFileReader) : BaseDexFileReader by reader {
    private val classes = HashMap<String, DexClassNode>()

    /** They need Java 8, the converter makes classes for an older one. */
    val interfacesWithCode = mutableListOf<String>()

    override fun accept(visitor: DexFileVisitor, config: Int) {
        val file = DexFileNode()
        reader.accept(file, config)
        file.clzs.forEach { classes[it.className] = it }
        interfacesWithCode += file.clzs.filter { type ->
            type.access and ACC_INTERFACE != 0 &&
                type.methods.orEmpty().any { it.codeNode != null && it.method.name != "<clinit>" }
        }.map { it.className.removePrefix("L").removeSuffix(";") }
        // A constructor that's added has nothing to repair
        val methods = file.clzs.flatMap { it.methods.orEmpty() }
        methods.forEach { method -> method.codeNode?.let { if (isAffected(method, it)) repair(method, it) } }
        file.accept(visitor)
    }

    override fun accept(visitor: DexFileVisitor) = accept(visitor, 0)

    private fun isAffected(method: DexMethodNode, code: DexCodeNode): Boolean {
        if (method.method.name == CONSTRUCTOR) return true
        val made = code.stmts.mapNotNullTo(HashSet()) { stmt -> (stmt as? TypeStmtNode)?.takeIf { it.isNew }?.type }
        val called = code.stmts.mapNotNullTo(HashSet()) { stmt ->
            (stmt as? MethodStmtNode)?.takeIf { it.method.name == CONSTRUCTOR }?.method?.owner
        }
        return made != called
    }

    private val TypeStmtNode.isNew get() = op == Op.NEW_INSTANCE

    private fun repair(method: DexMethodNode, code: DexCodeNode) {
        val owner = method.method.owner
        val self = if (method.method.name == CONSTRUCTOR) code.totalRegister - size(method.method) else -1
        types(code, self, owner).forEachIndexed { index, types ->
            val call = code.stmts[index] as? MethodStmtNode ?: return@forEachIndexed
            if (call.method.name != CONSTRUCTOR) return@forEachIndexed
            val register = call.args[0]
            val type = types?.get(register) ?: return@forEachIndexed
            val called = call.method.owner
            if (type == called) return@forEachIndexed
            // Only an object that is being made by its own constructor can use the one of the parent
            val isSelf = self >= 0 && type == owner && !types.containsKey(NEW - register)
            val to = if (isSelf) classes[type]?.superClass else type
            if (to == null || to == called || !add(to, call.method)) return@forEachIndexed
            code.stmts[index] = MethodStmtNode(call.op, call.args, Method(to, CONSTRUCTOR, call.method.proto))
        }
    }

    /** Which type the object in a register has, before each statement. */
    private fun types(code: DexCodeNode, self: Int, owner: String): Array<Map<Int, String>?> {
        val stmts = code.stmts
        val labels = HashMap<DexLabel, Int>()
        stmts.forEachIndexed { index, stmt -> if (stmt is DexLabelStmtNode) labels[stmt.label] = index }
        val before = arrayOfNulls<Map<Int, String>>(stmts.size)
        val todo = ArrayDeque<Int>()

        fun reach(index: Int, types: Map<Int, String>) {
            if (index >= stmts.size) return
            val known = before[index]
            val merged = known?.filter { (register, type) -> types[register] == type } ?: types
            if (known == null || merged.size != known.size) {
                before[index] = merged
                todo += index
            }
        }

        val start = if (self >= 0) mapOf(self to owner) else emptyMap()
        reach(0, start)
        code.tryStmts?.forEach { block -> block.handler.forEach { reach(labels.getValue(it), start) } }
        while (todo.isNotEmpty()) {
            val index = todo.removeLast()
            val stmt = stmts[index]
            var types = before[index]!!
            when (stmt) {
                is TypeStmtNode -> if (stmt.isNew) types = types + (stmt.a to stmt.type) + (NEW - stmt.a to stmt.type)
                is Stmt2RNode -> if (stmt.op in MOVES) {
                    types = types - stmt.a - (NEW - stmt.a)
                    before[index]!![stmt.b]?.let { types = types + (stmt.a to it) }
                    before[index]!![NEW - stmt.b]?.let { types = types + (NEW - stmt.a to it) }
                }
                is JumpStmtNode -> reach(labels.getValue(stmt.label), types)
                is BaseSwitchStmtNode -> stmt.labels.forEach { reach(labels.getValue(it), types) }
                else -> Unit
            }
            val ends = stmt.op in GOTOS || (stmt is Stmt0RNode && stmt.op == Op.RETURN_VOID)
            if (!ends && (stmt.op == null || stmt.op.canContinue())) reach(index + 1, types)
        }
        return before
    }

    /** @return whether the class has the constructor now */
    private fun add(type: String, called: Method): Boolean {
        if (type == called.owner) return true
        val node = classes[type] ?: return false
        val method = Method(type, CONSTRUCTOR, called.proto)
        if (node.methods.orEmpty().any { it.method == method }) return true
        val parent = node.superClass ?: return false
        if (!add(parent, called)) return false
        val visitor = node.visitMethod(ACC_PUBLIC or ACC_CONSTRUCTOR, method).visitCode()
        val size = size(method)
        visitor.visitRegister(size)
        visitor.visitMethodStmt(Op.INVOKE_DIRECT_RANGE, registers(method), Method(parent, CONSTRUCTOR, called.proto))
        visitor.visitStmt0R(Op.RETURN_VOID)
        visitor.visitEnd()
        return true
    }

    /** The first register of the object and of each value, numbers can have two. */
    private fun registers(method: Method) = IntArray(size(method)) { it }

    private fun size(method: Method) = 1 +
        method.parameterTypes.sumOf { type ->
            if (type == "J" || type == "D") 2 else 1
        }

    private companion object {
        const val CONSTRUCTOR = "<init>"
        const val ACC_PUBLIC = 0x1
        const val ACC_INTERFACE = 0x200
        const val ACC_CONSTRUCTOR = 0x10000

        /** Registers are remembered a second time, below 0, when their object is a new one. */
        const val NEW = -1
        val MOVES = setOf(Op.MOVE_OBJECT, Op.MOVE_OBJECT_FROM16, Op.MOVE_OBJECT_16)
        val GOTOS = setOf(Op.GOTO, Op.GOTO_16, Op.GOTO_32)
    }
}
