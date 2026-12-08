package io.github.harrythecake.cakelua.riscv;

import java.util.function.LongSupplier;

/**
 * A RISC-V CPU for script packs ({@code riscv.new}): RV32IM, little-endian, one flat memory from address 0. No
 * privileged mode, CSRs, interrupts or MMU: {@code ecall} and {@code ebreak} stop {@link #run} and hand control back
 * to the script (which plays the operating system), {@code fence} does nothing. Anything wrong (an unknown
 * instruction, a jump or access outside memory) stops it with a {@link Stop#FAULT} and leaves pc on that
 * instruction. Nothing here can reach outside its own memory array.
 */
public final class Rv32 {
	public enum Stop {
		/** Ran the number of steps asked for. */
		STEPS,
		/** Its time slice ran out first. */
		TIME,
		ECALL,
		EBREAK,
		FAULT
	}

	/** How often (steps) {@link #run} looks at the clock. */
	private static final int CLOCK_EVERY = 4096;

	private final byte[] mem;
	private final int[] x = new int[32];
	private int pc;
	private String fault = "";

	public Rv32(int memoryBytes) {
		mem = new byte[memoryBytes];
	}

	public int memorySize() {
		return mem.length;
	}

	public int reg(int i) {
		return x[i];
	}

	public void setReg(int i, int v) {
		if (i != 0) x[i] = v;
	}

	public int pc() {
		return pc;
	}

	public void setPc(int v) {
		pc = v;
	}

	/** Why the last FAULT happened. */
	public String fault() {
		return fault;
	}

	/** Copies bytes in; false when they don't fit. */
	public boolean write(long address, byte[] data) {
		if (address < 0 || address + data.length > mem.length) return false;
		System.arraycopy(data, 0, mem, (int) address, data.length);
		return true;
	}

	/** A copy of memory, or null when the range doesn't fit. */
	public byte[] read(long address, int length) {
		if (address < 0 || length < 0 || address + length > mem.length) return null;
		byte[] out = new byte[length];
		System.arraycopy(mem, (int) address, out, 0, length);
		return out;
	}

	/** Steps run by the last {@link #run}. */
	private long done;

	public long done() {
		return done;
	}

	/**
	 * Runs at most {@code maxSteps} instructions, or until {@code clock} passes {@code deadlineNanos} (looked at every
	 * {@value #CLOCK_EVERY} steps), an ecall/ebreak, or a fault. ecall/ebreak count as a step and leave pc after them.
	 */
	public Stop run(long maxSteps, long deadlineNanos, LongSupplier clock) {
		final byte[] m = mem;
		final int[] r = x;
		final int size = m.length;
		int p = pc;
		long n = 0;
		Stop stop = Stop.STEPS;
		try {
			while (n < maxSteps) {
				if ((n & (CLOCK_EVERY - 1)) == 0 && n > 0 && clock.getAsLong() - deadlineNanos >= 0) {
					stop = Stop.TIME;
					break;
				}
				if (p < 0 || p > size - 4 || (p & 3) != 0) {
					fault = p < 0 || p > size - 4 ? "jumped outside memory to " + hex(p) : "jumped to an unaligned address " + hex(p);
					stop = Stop.FAULT;
					break;
				}
				int ins = (m[p] & 0xFF) | (m[p + 1] & 0xFF) << 8 | (m[p + 2] & 0xFF) << 16 | m[p + 3] << 24;
				int rd = ins >>> 7 & 31;
				int f3 = ins >>> 12 & 7;
				int a = r[ins >>> 15 & 31];
				int next = p + 4;
				switch (ins & 0x7F) {
					case 0x13 -> { // OP-IMM
						int imm = ins >> 20;
						int v = switch (f3) {
							case 0 -> a + imm;
							case 1 -> a << (imm & 31);
							case 2 -> a < imm ? 1 : 0;
							case 3 -> Integer.compareUnsigned(a, imm) < 0 ? 1 : 0;
							case 4 -> a ^ imm;
							case 5 -> (ins & 0x40000000) != 0 ? a >> (imm & 31) : a >>> (imm & 31);
							case 6 -> a | imm;
							default -> a & imm;
						};
						if (rd != 0) r[rd] = v;
					}
					case 0x33 -> { // OP, incl. M
						int b = r[ins >>> 20 & 31];
						int f7 = ins >>> 25;
						int v;
						if (f7 == 1) {
							v = switch (f3) {
								case 0 -> a * b;
								case 1 -> (int) ((long) a * b >> 32);
								case 2 -> (int) ((long) a * Integer.toUnsignedLong(b) >> 32);
								case 3 -> (int) (Integer.toUnsignedLong(a) * Integer.toUnsignedLong(b) >>> 32);
								case 4 -> b == 0 ? -1 : (a == Integer.MIN_VALUE && b == -1 ? a : a / b);
								case 5 -> b == 0 ? -1 : Integer.divideUnsigned(a, b);
								case 6 -> b == 0 ? a : (a == Integer.MIN_VALUE && b == -1 ? 0 : a % b);
								default -> b == 0 ? a : Integer.remainderUnsigned(a, b);
							};
						} else {
							boolean alt = f7 == 0x20;
							v = switch (f3) {
								case 0 -> alt ? a - b : a + b;
								case 1 -> a << (b & 31);
								case 2 -> a < b ? 1 : 0;
								case 3 -> Integer.compareUnsigned(a, b) < 0 ? 1 : 0;
								case 4 -> a ^ b;
								case 5 -> alt ? a >> (b & 31) : a >>> (b & 31);
								case 6 -> a | b;
								default -> a & b;
							};
						}
						if (rd != 0) r[rd] = v;
					}
					case 0x63 -> { // BRANCH
						int b = r[ins >>> 20 & 31];
						boolean take = switch (f3) {
							case 0 -> a == b;
							case 1 -> a != b;
							case 4 -> a < b;
							case 5 -> a >= b;
							case 6 -> Integer.compareUnsigned(a, b) < 0;
							case 7 -> Integer.compareUnsigned(a, b) >= 0;
							default -> {
								fault = "unknown branch at " + hex(p);
								stop = Stop.FAULT;
								yield false;
							}
						};
						if (stop == Stop.FAULT) break;
						if (take) {
							int imm = (ins >> 31) << 12 | (ins >>> 7 & 1) << 11 | (ins >>> 25 & 0x3F) << 5 | (ins >>> 8 & 0xF) << 1;
							next = p + imm;
						}
					}
					case 0x03 -> { // LOAD
						int addr = a + (ins >> 20);
						int width = f3 & 3;
						int len = 1 << width;
						if (width == 3 || addr < 0 || addr > size - len) {
							fault = "load outside memory at " + hex(addr) + " (pc " + hex(p) + ")";
							stop = Stop.FAULT;
							break;
						}
						int v = switch (f3) {
							case 0 -> m[addr];
							case 1 -> (short) ((m[addr] & 0xFF) | m[addr + 1] << 8);
							case 2 -> (m[addr] & 0xFF) | (m[addr + 1] & 0xFF) << 8 | (m[addr + 2] & 0xFF) << 16 | m[addr + 3] << 24;
							case 4 -> m[addr] & 0xFF;
							case 5 -> (m[addr] & 0xFF) | (m[addr + 1] & 0xFF) << 8;
							default -> {
								fault = "unknown load at " + hex(p);
								stop = Stop.FAULT;
								yield 0;
							}
						};
						if (stop == Stop.FAULT) break;
						if (rd != 0) r[rd] = v;
					}
					case 0x23 -> { // STORE
						int addr = a + ((ins >> 25) << 5 | (ins >>> 7 & 31));
						int b = r[ins >>> 20 & 31];
						int len = 1 << (f3 & 3);
						if (f3 > 2 || addr < 0 || addr > size - len) {
							fault = "store outside memory at " + hex(addr) + " (pc " + hex(p) + ")";
							stop = Stop.FAULT;
							break;
						}
						m[addr] = (byte) b;
						if (f3 >= 1) m[addr + 1] = (byte) (b >>> 8);
						if (f3 == 2) {
							m[addr + 2] = (byte) (b >>> 16);
							m[addr + 3] = (byte) (b >>> 24);
						}
					}
					case 0x37 -> { // LUI
						if (rd != 0) r[rd] = ins & 0xFFFFF000;
					}
					case 0x17 -> { // AUIPC
						if (rd != 0) r[rd] = p + (ins & 0xFFFFF000);
					}
					case 0x6F -> { // JAL
						int imm = (ins >> 31) << 20 | (ins >>> 12 & 0xFF) << 12 | (ins >>> 20 & 1) << 11 | (ins >>> 21 & 0x3FF) << 1;
						if (rd != 0) r[rd] = next;
						next = p + imm;
					}
					case 0x67 -> { // JALR
						int t = (a + (ins >> 20)) & ~1;
						if (rd != 0) r[rd] = next;
						next = t;
					}
					case 0x0F -> { // FENCE: nothing to order here
					}
					case 0x73 -> { // SYSTEM
						if (ins == 0x00000073) stop = Stop.ECALL;
						else if (ins == 0x00100073) stop = Stop.EBREAK;
						else {
							fault = "unsupported system instruction " + hex(ins) + " at " + hex(p);
							stop = Stop.FAULT;
						}
					}
					default -> {
						fault = "unknown instruction " + hex(ins) + " at " + hex(p);
						stop = Stop.FAULT;
					}
				}
				if (stop == Stop.FAULT) break;
				p = next;
				n++;
				if (stop != Stop.STEPS) break;
			}
		} finally {
			pc = p;
			done = n;
		}
		return stop;
	}

	private static String hex(int v) {
		return String.format("0x%08x", v);
	}
}
