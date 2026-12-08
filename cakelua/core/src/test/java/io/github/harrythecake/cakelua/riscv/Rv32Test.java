package io.github.harrythecake.cakelua.riscv;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Rv32Test {
	// a tiny assembler for the tests
	static int r(int f7, int rs2, int rs1, int f3, int rd, int op) {
		return f7 << 25 | rs2 << 20 | rs1 << 15 | f3 << 12 | rd << 7 | op;
	}

	static int i(int imm, int rs1, int f3, int rd, int op) {
		return (imm & 0xFFF) << 20 | rs1 << 15 | f3 << 12 | rd << 7 | op;
	}

	static int s(int imm, int rs2, int rs1, int f3) {
		imm &= 0xFFF;
		return (imm >> 5) << 25 | rs2 << 20 | rs1 << 15 | f3 << 12 | (imm & 31) << 7 | 0x23;
	}

	static int b(int imm, int rs2, int rs1, int f3) {
		imm &= 0x1FFF;
		return (imm >> 12 & 1) << 31 | (imm >> 5 & 0x3F) << 25 | rs2 << 20 | rs1 << 15 | f3 << 12 | (imm >> 1 & 0xF) << 8 | (imm >> 11 & 1) << 7 | 0x63;
	}

	static int jal(int imm, int rd) {
		imm &= 0x1FFFFF;
		return (imm >> 20 & 1) << 31 | (imm >> 1 & 0x3FF) << 21 | (imm >> 11 & 1) << 20 | (imm >> 12 & 0xFF) << 12 | rd << 7 | 0x6F;
	}

	static int addi(int rd, int rs1, int imm) {
		return i(imm, rs1, 0, rd, 0x13);
	}

	static int lui(int rd, int imm20) {
		return imm20 << 12 | rd << 7 | 0x37;
	}

	static final int ECALL = 0x73;
	static final int EBREAK = 0x00100073;

	static Rv32 load(int... words) {
		Rv32 cpu = new Rv32(4096);
		byte[] data = new byte[words.length * 4];
		for (int k = 0; k < words.length; k++) {
			data[k * 4] = (byte) words[k];
			data[k * 4 + 1] = (byte) (words[k] >>> 8);
			data[k * 4 + 2] = (byte) (words[k] >>> 16);
			data[k * 4 + 3] = (byte) (words[k] >>> 24);
		}
		assertTrue(cpu.write(0, data));
		return cpu;
	}

	static Rv32.Stop run(Rv32 cpu) {
		return cpu.run(1_000_000, Long.MAX_VALUE, () -> 0L);
	}

	@Test
	void theBenchmarkLoop() {
		// the loop from the Lua benchmark: add, xori, slli, sw, lw, or, addi, blt
		Rv32 cpu = load(0x93, 0x113, 0x1001b7, 0x10000313, 0x110133, 0x5514213, 0x321293, 0x532023, 0x32383, 0x13e433, 0x108093, 0xfe30c2e3, 0x100073);
		assertEquals(Rv32.Stop.STEPS, cpu.run(4 + 8 * 1000, Long.MAX_VALUE, () -> 0L));
		assertEquals(1000, cpu.reg(1));
		assertEquals(4 + 8 * 1000, cpu.done());
	}

	@Test
	void arithmeticAndM() {
		Rv32 cpu = load(
				addi(1, 0, -7), addi(2, 0, 3),
				r(0, 2, 1, 0, 3, 0x33),      // add  x3 = -4
				r(0x20, 2, 1, 0, 4, 0x33),   // sub  x4 = -10
				r(1, 2, 1, 0, 5, 0x33),      // mul  x5 = -21
				r(1, 2, 1, 4, 6, 0x33),      // div  x6 = -2 (towards zero)
				r(1, 2, 1, 6, 7, 0x33),      // rem  x7 = -1
				r(1, 0, 1, 4, 8, 0x33),      // div by 0 = -1
				r(1, 0, 1, 7, 9, 0x33),      // remu by 0 = x1
				r(1, 2, 1, 3, 10, 0x33),     // mulhu
				i(1, 1, 3, 11, 0x13),        // sltiu x11 = (unsigned -7 < 1) = 0
				r(0, 2, 1, 2, 12, 0x33),     // slt x12 = 1
				i(0x400 | 1, 1, 5, 13, 0x13), // srai x13 = -7 >> 1 = -4
				i(1, 1, 5, 14, 0x13),        // srli
				r(0, 0, 0, 0, 0, 0x33) | 0,  // add x0 (stays 0)
				addi(0, 0, 5),               // x0 stays 0
				EBREAK);
		assertEquals(Rv32.Stop.EBREAK, run(cpu));
		assertEquals(-4, cpu.reg(3));
		assertEquals(-10, cpu.reg(4));
		assertEquals(-21, cpu.reg(5));
		assertEquals(-2, cpu.reg(6));
		assertEquals(-1, cpu.reg(7));
		assertEquals(-1, cpu.reg(8));
		assertEquals(-7, cpu.reg(9));
		assertEquals((int) ((Integer.toUnsignedLong(-7) * 3) >>> 32), cpu.reg(10));
		assertEquals(0, cpu.reg(11));
		assertEquals(1, cpu.reg(12));
		assertEquals(-4, cpu.reg(13));
		assertEquals(-7 >>> 1, cpu.reg(14));
		assertEquals(0, cpu.reg(0));
		assertEquals(17 * 4, cpu.pc(), "pc after the ebreak");
	}

	@Test
	void loadsStoresBranchesJumps() {
		Rv32 cpu = load(
				addi(1, 0, 0x400),          // x1 = 1024 (data)
				addi(2, 0, -2),             // x2 = 0xFFFFFFFE
				s(0, 2, 1, 2),              // sw
				i(0, 1, 0, 3, 0x03),        // lb  x3 = -2
				i(0, 1, 4, 4, 0x03),        // lbu x4 = 254
				i(0, 1, 1, 5, 0x03),        // lh  x5 = -2
				i(0, 1, 5, 6, 0x03),        // lhu x6 = 65534
				b(8, 2, 0, 6),              // bltu x0, x2 → skip next
				addi(7, 0, 99),             // skipped
				jal(8, 8),                  // x8 = pc+4, jump over the next
				addi(7, 0, 98),             // skipped
				ECALL);
		assertEquals(Rv32.Stop.ECALL, run(cpu));
		assertEquals(-2, cpu.reg(3));
		assertEquals(254, cpu.reg(4));
		assertEquals(-2, cpu.reg(5));
		assertEquals(65534, cpu.reg(6));
		assertEquals(0, cpu.reg(7), "both skipped");
		assertEquals(10 * 4, cpu.reg(8), "jal's link");
		assertEquals(12 * 4, cpu.pc());
	}

	@Test
	void faultsStopAndStay() {
		Rv32 bad = load(0xFFFFFFFF);
		assertEquals(Rv32.Stop.FAULT, run(bad));
		assertTrue(bad.fault().contains("unknown instruction"), bad.fault());
		assertEquals(0, bad.pc());

		Rv32 load = load(lui(1, 0x10), i(0, 1, 2, 2, 0x03)); // lw from 65536, outside 4096 bytes
		assertEquals(Rv32.Stop.FAULT, run(load));
		assertTrue(load.fault().contains("load outside memory"), load.fault());
		assertEquals(4, load.pc());

		Rv32 jump = load(jal(8000, 0));
		assertEquals(Rv32.Stop.FAULT, run(jump));
		assertTrue(jump.fault().contains("outside memory"), jump.fault());
	}

	@Test
	void stopsWhenItsTimeIsUp() {
		Rv32 cpu = load(jal(0, 0)); // jumps to itself forever
		long[] now = {0};
		Rv32.Stop stop = cpu.run(Long.MAX_VALUE, 100, () -> now[0] += 50);
		assertEquals(Rv32.Stop.TIME, stop);
		assertTrue(cpu.done() > 0 && cpu.done() <= 4096 * 2, String.valueOf(cpu.done()));
	}
}
