package app.todo.data

/** Saved orders are plain lists of row ids, kept in preferences (no database column, so no migration). */
object OrderCodec {
    fun encode(ids: List<Long>): String = ids.joinToString(",")

    fun decode(text: String?): List<Long> =
        text.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()
}

/**
 * The user's own order for tasks. Tasks stay sorted by due date; the saved order only decides between tasks due the
 * same day, so dragging can never silently change a deadline. Tasks that are not in the saved order (new ones) come
 * after the ordered ones of their day, in creation order: "new tasks go to the end of their day".
 */
object TaskOrder {
    private fun <T> sorted(items: List<T>, order: List<Long>, day: (T) -> Long, id: (T) -> Long): List<T> {
        val rank = HashMap<Long, Int>(order.size * 2)
        order.forEachIndexed { i, v -> rank.putIfAbsent(v, i) }
        return items.sortedWith(
            compareBy<T>({ day(it) }, { rank[id(it)] ?: Int.MAX_VALUE }, { id(it) }),
        )
    }

    fun sort(items: List<TaskItem>, order: List<Long>): List<TaskItem> =
        if (order.isEmpty()) items else sorted(items, order, { it.task.dueDay }, { it.task.id })

    fun sortTasks(tasks: List<Task>, order: List<Long>): List<Task> =
        if (order.isEmpty()) tasks else sorted(tasks, order, { it.dueDay }, { it.id })

    /** [list] with the item at [from] moved to [to] (clamped). */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices) return list
        val target = to.coerceIn(0, list.lastIndex)
        if (target == from) return list
        val m = list.toMutableList()
        m.add(target, m.removeAt(from))
        return m
    }

    /** True when [id] has a neighbour due the same day in [section] on that side (-1 up, +1 down). */
    fun canMove(section: List<TaskItem>, id: Long, delta: Int): Boolean {
        val i = section.indexOfFirst { it.task.id == id }
        if (i < 0) return false
        val j = i + delta
        return j in section.indices && section[j].task.dueDay == section[i].task.dueDay
    }

    /** True when [id] shares its due day with another task in [section], so it can be dragged at all. */
    fun isReorderable(section: List<TaskItem>, id: Long): Boolean {
        val me = section.firstOrNull { it.task.id == id } ?: return false
        return section.count { it.task.dueDay == me.task.dueDay } > 1
    }

    /**
     * The ids of [id]'s day in [section] after moving it one place ([delta] -1 or 1), or null when the neighbour is
     * due another day (or there is none). Feed the result to [reorderSubset].
     */
    fun movedInDay(section: List<TaskItem>, id: Long, delta: Int): List<Long>? {
        if (!canMove(section, id, delta)) return null
        val day = section.first { it.task.id == id }.task.dueDay
        val ids = section.filter { it.task.dueDay == day }.map { it.task.id }
        return move(ids, ids.indexOf(id), ids.indexOf(id) + delta)
    }

    /**
     * [fullDay] is every task due one day in its current order; [subsetNew] is some of them in the order the user
     * wants (a section or a filtered view only shows some). The subset members take each other's places, and every
     * task not in the subset stays exactly where it was. Ids in [subsetNew] that are not in [fullDay] are ignored.
     */
    fun reorderSubset(fullDay: List<Long>, subsetNew: List<Long>): List<Long> {
        val members = fullDay.toSet()
        val queue = subsetNew.filter { it in members }.distinct().iterator()
        val inSubset = subsetNew.toSet()
        return fullDay.map { if (it in inSubset && queue.hasNext()) queue.next() else it }
    }

    /**
     * The saved order after a move is undone: each of [ids] that had a place in [before] and lost it goes back after
     * the nearest task that preceded it there (or to the front).
     */
    fun reinsert(order: List<Long>, before: List<Long>, ids: Set<Long>): List<Long> {
        val out = order.toMutableList()
        before.forEachIndexed { i, id ->
            if (id !in ids || id in out) return@forEachIndexed
            val previous = before.subList(0, i).lastOrNull { it in out }
            out.add(if (previous == null) 0 else out.indexOf(previous) + 1, id)
        }
        return out
    }

    /**
     * The saved order after one day was rearranged to [fullDayNew]: every other day keeps its place and finished or
     * deleted tasks (not in [existing]) are dropped, so the list cannot grow forever.
     */
    fun merge(order: List<Long>, fullDayNew: List<Long>, existing: Set<Long>): List<Long> {
        val day = fullDayNew.toSet()
        return order.filter { it !in day && it in existing } + fullDayNew
    }
}

/** The user's own order for the category chips, saved as category ids. New categories go to the end. */
object CategoryOrder {
    fun ordered(categories: List<Category>, order: List<Long>): List<Category> {
        if (order.isEmpty()) return categories
        val byId = categories.associateBy { it.id }
        val first = order.mapNotNull { byId[it] }.distinctBy { it.id }
        val used = first.map { it.id }.toSet()
        return first + categories.filter { it.id !in used }
    }

    /** The ids of [categories] as shown, after moving [id] by [delta] places. */
    fun moved(categories: List<Category>, id: Long, delta: Int): List<Long> {
        val ids = categories.map { it.id }
        val from = ids.indexOf(id)
        return TaskOrder.move(ids, from, from + delta)
    }
}
