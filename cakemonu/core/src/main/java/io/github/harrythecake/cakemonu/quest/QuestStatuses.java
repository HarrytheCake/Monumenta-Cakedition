package io.github.harrythecake.cakemonu.quest;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Every quest's {@link QuestStatus} from what the advancements say ({@link QuestMatcher.Completion}) and the
 * prerequisite graph. Rules:
 * <ul>
 *   <li>A quest its advancement calls done is {@link QuestStatus#DONE}, and so is every quest it needs (finishing a
 *       quest proves its prerequisites were finished).</li>
 *   <li>A prerequisite that isn't done (available, locked, or its advancement says not done) makes a quest
 *       {@link QuestStatus#LOCKED}.</li>
 *   <li>A quest known not done whose prerequisites are all done is {@link QuestStatus#AVAILABLE}.</li>
 *   <li>Everything else is {@link QuestStatus#UNKNOWN} (no advancement matched, or a prerequisite unknown).</li>
 * </ul>
 * The wiki's other requirements (dungeons, items) are shown as text, not checked: the client can't see them.
 * Monumenta quests have no level requirement. Plain Java.
 */
public final class QuestStatuses {
	public static final QuestStatuses EMPTY = new QuestStatuses(Map.of());

	private final Map<String, QuestStatus> statuses;

	private QuestStatuses(Map<String, QuestStatus> statuses) {
		this.statuses = Collections.unmodifiableMap(statuses);
	}

	public static QuestStatuses compute(QuestData data, Map<String, QuestMatcher.Completion> completion) {
		Set<String> done = new HashSet<>();
		Deque<String> todo = new ArrayDeque<>();
		for (Quest q : data.all()) {
			if (completion.get(q.id()) == QuestMatcher.Completion.DONE) {
				todo.add(q.id());
			}
		}
		while (!todo.isEmpty()) {
			String id = todo.poll();
			Quest q = data.get(id);
			if (q != null && done.add(id)) {
				todo.addAll(q.prerequisites());
			}
		}
		Map<String, QuestStatus> out = new LinkedHashMap<>();
		Map<String, QuestStatus> memo = new HashMap<>();
		for (Quest q : data.all()) {
			out.put(q.id(), status(q.id(), data, completion, done, memo, new HashSet<>()));
		}
		return new QuestStatuses(out);
	}

	private static QuestStatus status(String id, QuestData data, Map<String, QuestMatcher.Completion> completion, Set<String> done,
			Map<String, QuestStatus> memo, Set<String> visiting) {
		QuestStatus known = memo.get(id);
		if (known != null) {
			return known;
		}
		if (done.contains(id)) {
			memo.put(id, QuestStatus.DONE);
			return QuestStatus.DONE;
		}
		Quest q = data.get(id);
		if (q == null || !visiting.add(id)) {
			return QuestStatus.UNKNOWN; // not a quest we know, or a loop in the wiki's prerequisites
		}
		boolean blocked = false;
		boolean unsure = false;
		for (String p : q.prerequisites()) {
			QuestStatus s = status(p, data, completion, done, memo, visiting);
			if (s == QuestStatus.AVAILABLE || s == QuestStatus.LOCKED || s != QuestStatus.DONE && completion.get(p) == QuestMatcher.Completion.NOT_DONE) {
				blocked = true; // that prerequisite isn't finished
			} else if (s == QuestStatus.UNKNOWN) {
				unsure = true;
			}
		}
		visiting.remove(id);
		QuestStatus result;
		if (blocked) {
			result = QuestStatus.LOCKED;
		} else if (!unsure && completion.get(id) == QuestMatcher.Completion.NOT_DONE) {
			result = QuestStatus.AVAILABLE;
		} else {
			result = QuestStatus.UNKNOWN;
		}
		memo.put(id, result);
		return result;
	}

	public QuestStatus get(String id) {
		return statuses.getOrDefault(id, QuestStatus.UNKNOWN);
	}

	public Map<String, QuestStatus> all() {
		return statuses;
	}

	/** How many quests have each status. */
	public Map<QuestStatus, Integer> counts() {
		Map<QuestStatus, Integer> out = new EnumMap<>(QuestStatus.class);
		for (QuestStatus s : QuestStatus.values()) {
			out.put(s, 0);
		}
		for (QuestStatus s : statuses.values()) {
			out.merge(s, 1, Integer::sum);
		}
		return out;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof QuestStatuses other && statuses.equals(other.statuses);
	}

	@Override
	public int hashCode() {
		return statuses.hashCode();
	}
}
