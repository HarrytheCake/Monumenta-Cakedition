package io.github.harrythecake.cakemonu.quest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * The quest flowchart's layout (plain Java, unit-tested): one view per tab ("Main story" = every main quest and
 * specialization trial; then one per region). In a view, quests linked by prerequisites are laid out left to right in
 * layers (a quest one column right of its latest prerequisite), each connected group below the last, and quests with
 * no links in the view in a grid at the bottom. A prerequisite from outside the view (another region, or a side quest
 * before a main one) becomes a small stub box in front of the quest that needs it. Units are GUI pixels at zoom 1.
 */
public final class QuestFlow {
	public static final int NODE_W = 130;
	public static final int NODE_H = 18;
	public static final int STUB_H = 12;
	public static final int GAP_X = 34;
	public static final int GAP_Y = 6;
	public static final int GROUP_GAP = 16;
	/** Room above the grid of unlinked quests for its heading. */
	public static final int HEADING = 14;
	/** View id of the main story tab. */
	public static final String MAIN = "main";

	/** One box. {@code stub}: a prerequisite from outside the view (drawn small, a click opens it in its own view). */
	public record Node(String quest, int x, int y, int w, int h, boolean stub) {
		public boolean contains(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	/** A prerequisite link: {@code from} must be done before {@code to} (node indexes). */
	public record Edge(int from, int to) {
	}

	/**
	 * A laid-out view. {@code gridTop}: y of the "no links" heading, or -1 without unlinked quests.
	 */
	public record Graph(String view, List<Node> nodes, List<Edge> edges, int width, int height, int gridTop) {
		/** The first real (not stub) node of a quest, or -1. */
		public int indexOf(String quest) {
			for (int i = 0; i < nodes.size(); i++) {
				if (!nodes.get(i).stub() && nodes.get(i).quest().equals(quest)) {
					return i;
				}
			}
			return -1;
		}

		public @Nullable Node at(double x, double y) {
			for (int i = nodes.size() - 1; i >= 0; i--) {
				if (nodes.get(i).contains(x, y)) {
					return nodes.get(i);
				}
			}
			return null;
		}
	}

	private QuestFlow() {
	}

	/** The tabs: "main", then the regions in the wiki's order. */
	public static List<String> views(QuestData data) {
		List<String> v = new ArrayList<>();
		v.add(MAIN);
		v.addAll(data.regions());
		return v;
	}

	/** The view a quest is shown in when opened from elsewhere: its region (every quest has one there). */
	public static String home(Quest q) {
		return q.region().isEmpty() ? MAIN : q.region();
	}

	public static boolean inView(Quest q, String view) {
		return MAIN.equals(view) ? q.main() : view.equals(q.region());
	}

	public static Graph layout(QuestData data, String view) {
		List<Quest> members = new ArrayList<>();
		for (Quest q : data.all()) {
			if (inView(q, view)) {
				members.add(q);
			}
		}
		Map<String, Quest> in = new LinkedHashMap<>();
		members.forEach(q -> in.put(q.id(), q));
		// links inside the view (child -> its prerequisites in the view) and from outside
		Map<String, List<String>> parents = new HashMap<>();
		Map<String, List<String>> children = new HashMap<>();
		Map<String, List<String>> outside = new HashMap<>();
		for (Quest q : members) {
			for (String p : q.prerequisites()) {
				if (p.equals(q.id()) || data.get(p) == null) {
					continue;
				}
				if (in.containsKey(p)) {
					parents.computeIfAbsent(q.id(), k -> new ArrayList<>()).add(p);
					children.computeIfAbsent(p, k -> new ArrayList<>()).add(q.id());
				} else {
					outside.computeIfAbsent(q.id(), k -> new ArrayList<>()).add(p);
				}
			}
		}
		Comparator<Quest> order = MAIN.equals(view)
				? Comparator.comparingInt((Quest q) -> q.mainOrder() < 0 ? Integer.MAX_VALUE : q.mainOrder()).thenComparing(Quest::name, String.CASE_INSENSITIVE_ORDER)
				: Comparator.comparing(Quest::name, String.CASE_INSENSITIVE_ORDER);
		// connected groups (links in either direction, outside prerequisites count as a link)
		List<List<Quest>> groups = new ArrayList<>();
		List<Quest> loose = new ArrayList<>();
		Set<String> seen = new LinkedHashSet<>();
		List<Quest> sorted = new ArrayList<>(members);
		sorted.sort(order);
		for (Quest q : sorted) {
			if (seen.contains(q.id())) {
				continue;
			}
			boolean linked = parents.containsKey(q.id()) || children.containsKey(q.id()) || outside.containsKey(q.id());
			if (!linked) {
				seen.add(q.id());
				loose.add(q);
				continue;
			}
			List<Quest> group = new ArrayList<>();
			ArrayDeque<String> todo = new ArrayDeque<>();
			todo.add(q.id());
			seen.add(q.id());
			while (!todo.isEmpty()) {
				String id = todo.poll();
				group.add(in.get(id));
				for (String n : concat(parents.get(id), children.get(id))) {
					if (seen.add(n)) {
						todo.add(n);
					}
				}
			}
			group.sort(order);
			groups.add(group);
		}
		groups.sort(Comparator.comparingInt((List<Quest> g) -> -g.size()));

		List<Node> nodes = new ArrayList<>();
		List<Edge> edges = new ArrayList<>();
		int top = 0;
		int width = 0;
		for (List<Quest> group : groups) {
			Map<String, Integer> depth = new HashMap<>();
			for (Quest q : group) {
				depth(q.id(), parents, depth, new LinkedHashSet<>());
			}
			boolean stubs = group.stream().anyMatch(q -> outside.containsKey(q.id()));
			int shift = stubs ? 1 : 0;  // column 0 holds the stubs when there are any
			int columns = 0;
			for (int d : depth.values()) {
				columns = Math.max(columns, d + 1 + shift);
			}
			List<List<String>> cols = new ArrayList<>();
			for (int i = 0; i < columns; i++) {
				cols.add(new ArrayList<>());
			}
			for (Quest q : group) {
				cols.get(depth.get(q.id()) + shift).add(q.id());
			}
			// order inside a column by the parents' rows (a few passes), so lines cross less
			Map<String, Double> row = new HashMap<>();
			for (List<String> c : cols) {
				for (int i = 0; i < c.size(); i++) {
					row.put(c.get(i), (double) i);
				}
			}
			for (int pass = 0; pass < 4; pass++) {
				for (int ci = shift + 1; ci < cols.size(); ci++) {
					List<String> c = cols.get(ci);
					Map<String, Double> key = new HashMap<>();
					for (String id : c) {
						key.put(id, mean(parents.get(id), row, row.get(id)));
					}
					c.sort(Comparator.comparingDouble(key::get));
					for (int i = 0; i < c.size(); i++) {
						row.put(c.get(i), (double) i);
					}
				}
			}
			// stubs: one per (outside prerequisite, quest needing it) pair, placed in column 0 near the quest's row
			Map<String, Integer> index = new HashMap<>();
			int groupRows = 0;
			for (int ci = shift; ci < cols.size(); ci++) {
				groupRows = Math.max(groupRows, cols.get(ci).size());
			}
			for (int ci = shift; ci < cols.size(); ci++) {
				List<String> c = cols.get(ci);
				for (int i = 0; i < c.size(); i++) {
					index.put(c.get(i), nodes.size());
					nodes.add(new Node(c.get(i), ci * (NODE_W + GAP_X), top + i * (NODE_H + GAP_Y), NODE_W, NODE_H, false));
				}
			}
			int stubY = top;
			int groupBottom = top + Math.max(0, groupRows * (NODE_H + GAP_Y) - GAP_Y);
			if (stubs) {
				for (Quest q : group) {
					List<String> out = outside.get(q.id());
					if (out == null) {
						continue;
					}
					Node target = nodes.get(index.get(q.id()));
					for (String p : out) {
						int y = Math.max(stubY, target.y() + (NODE_H - STUB_H) / 2);
						int stub = nodes.size();
						nodes.add(new Node(p, 0, y, NODE_W, STUB_H, true));
						edges.add(new Edge(stub, index.get(q.id())));
						stubY = y + STUB_H + 3;
					}
				}
				groupBottom = Math.max(groupBottom, stubY - 3);
			}
			for (Quest q : group) {
				for (String p : parents.getOrDefault(q.id(), List.of())) {
					edges.add(new Edge(index.get(p), index.get(q.id())));
				}
			}
			width = Math.max(width, columns * (NODE_W + GAP_X) - GAP_X);
			top = groupBottom + GROUP_GAP;
		}
		int gridTop = -1;
		if (!loose.isEmpty()) {
			gridTop = top;
			int perRow = Math.max(4, Math.min(8, (width + GAP_X) / (NODE_W + GAP_X)));
			int y0 = top + HEADING;
			for (int i = 0; i < loose.size(); i++) {
				int x = i % perRow * (NODE_W + GAP_X / 2);
				int y = y0 + i / perRow * (NODE_H + GAP_Y);
				nodes.add(new Node(loose.get(i).id(), x, y, NODE_W, NODE_H, false));
			}
			width = Math.max(width, perRow * (NODE_W + GAP_X / 2) - GAP_X / 2);
			top = y0 + ((loose.size() + perRow - 1) / perRow) * (NODE_H + GAP_Y) - GAP_Y;
		} else {
			top -= GROUP_GAP;
		}
		return new Graph(view, nodes, edges, width, Math.max(0, top), gridTop);
	}

	/** Longest chain of prerequisites before {@code id} inside the view (loops count as 0). */
	private static int depth(String id, Map<String, List<String>> parents, Map<String, Integer> memo, Set<String> path) {
		Integer known = memo.get(id);
		if (known != null) {
			return known;
		}
		if (!path.add(id)) {
			return 0;
		}
		int d = 0;
		for (String p : parents.getOrDefault(id, List.of())) {
			d = Math.max(d, depth(p, parents, memo, path) + 1);
		}
		path.remove(id);
		memo.put(id, d);
		return d;
	}

	private static double mean(@Nullable List<String> ids, Map<String, Double> row, double fallback) {
		if (ids == null || ids.isEmpty()) {
			return fallback;
		}
		double sum = 0;
		for (String id : ids) {
			sum += row.getOrDefault(id, fallback);
		}
		return sum / ids.size();
	}

	private static List<String> concat(@Nullable List<String> a, @Nullable List<String> b) {
		List<String> out = new ArrayList<>();
		if (a != null) {
			out.addAll(a);
		}
		if (b != null) {
			out.addAll(b);
		}
		return out;
	}

	/** Every quest that must be done before {@code id} (all prerequisites, transitively), for highlighting. */
	public static Set<String> ancestors(QuestData data, String id) {
		Set<String> out = new LinkedHashSet<>();
		ArrayDeque<String> todo = new ArrayDeque<>();
		todo.add(id);
		while (!todo.isEmpty()) {
			Quest q = data.get(todo.poll());
			if (q == null) {
				continue;
			}
			for (String p : q.prerequisites()) {
				if (!p.equals(id) && out.add(p)) {
					todo.add(p);
				}
			}
		}
		return out;
	}
}
