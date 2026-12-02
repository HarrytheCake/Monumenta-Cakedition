package io.github.harrythecake.cakelua.sandbox;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The environment a script pack starts with: exactly the listed globals and library functions. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SandboxEnvironmentTest {
	private Harness h;

	@BeforeEach
	void setUp() {
		h = new Harness();
	}

	@AfterEach
	void tearDown() {
		h.close();
	}

	private String keys(String table) {
		Outcome o = h.attack("""
				local names = {}
				for k, v in pairs(%s) do if not (%s == _G and (k == "burn" or k == "oom")) then names[#names + 1] = k end end
				table.sort(names)
				return table.concat(names, ",")
				""".formatted(table, table));
		assertTrue(o.isDone(), o::toString);
		return o.first().toString();
	}

	@Test
	void globalsAreExactlyTheSafeList() {
		// Written out here, not read from SafeLibraries: a global added there must be added here on purpose.
		String expected = "_G,_VERSION,assert,bit32,coroutine,error,getmetatable,ipairs,load,math,next,os,pairs,pcall,"
				+ "print,rawequal,rawget,rawlen,rawset,require,select,setmetatable,string,table,tonumber,tostring,type,"
				+ "utf8,wait,waitUntil,xpcall";
		assertEquals(expected, keys("_G"));
		List<String> documented = new ArrayList<>(SafeLibraries.GLOBALS);
		documented.sort(null);
		assertEquals(expected, String.join(",", documented), "SafeLibraries.GLOBALS lists the same names");
	}

	@Test
	void osAndMathHoldExactlyTheseNames() {
		assertEquals("clock,date,time", keys("os"));
		assertEquals("abs,acos,asin,atan,atan2,ceil,cos,cosh,deg,exp,floor,fmod,frexp,huge,ldexp,log,log10,max,min,mod,"
				+ "modf,pi,pow,rad,random,randomseed,sin,sinh,sqrt,tan,tanh", keys("math"));
	}

	@Test
	void stringLibraryIsExactlyTheSafeList() {
		assertEquals("byte,char,find,format,gmatch,gsub,len,lower,match,pack,packsize,rep,reverse,sub,unpack,upper", keys("string"));
	}

	@Test
	void tableLibraryIsExactlyTheSafeList() {
		assertEquals("concat,insert,move,pack,remove,sort,unpack", keys("table"));
	}

	@Test
	void coroutineLibraryIsExactlyTheStandardOne() {
		assertEquals("create,isyieldable,resume,running,status,wrap,yield", keys("coroutine"));
	}

	@Test
	void mathUtf8AndBit32HoldOnlyFunctionsAndNumbers() {
		Outcome o = h.attack("""
				for _, lib in ipairs({ math, utf8, bit32 }) do
				  for k, v in pairs(lib) do
				    local t = type(v)
				    if t ~= "function" and t ~= "number" and t ~= "string" then return k end
				  end
				end
				return "ok"
				""");
		assertEquals("ok", o.first().toString());
	}

	@Test
	void versionIsLua52() {
		assertEquals("Lua 5.2", h.attack("return _VERSION").first().toString());
	}
}
