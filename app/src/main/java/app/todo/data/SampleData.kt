package app.todo.data

/** One invented task: [dayOffset] days from today, and how many days ago it was finished (null = open). */
data class SampleTask(val title: String, val category: String, val dayOffset: Int, val doneDaysAgo: Int? = null)

/** Invented, believable tasks used by "Try with sample data". No real people or data. */
object SampleData {
    val categories = listOf("Work", "Personal", "Errands", "Learning")

    val tasks: List<SampleTask> = listOf(
        // overdue and today
        SampleTask("Send the weekly status update", "Work", -1),
        SampleTask("Review the design mock-ups", "Work", 0),
        SampleTask("Prepare slides for Thursday's demo", "Work", 0),
        SampleTask("Call the dentist to book a check-up", "Personal", 0),
        SampleTask("Pick up the dry cleaning", "Errands", 0),
        // this week
        SampleTask("Reply to the client's pricing question", "Work", 1),
        SampleTask("Buy a birthday gift for Sam", "Personal", 2),
        SampleTask("Renew the car insurance", "Errands", 2),
        SampleTask("Finish chapter 4 of the Kotlin course", "Learning", 3),
        SampleTask("Plan the weekend hike", "Personal", 4),
        SampleTask("Grocery shopping for the week", "Errands", 5),
        // later
        SampleTask("Write the quarterly report", "Work", 9),
        SampleTask("Practice 30 minutes of guitar", "Personal", 10),
        SampleTask("Build a small practice project", "Learning", 12),
        // completed
        SampleTask("Back up the laptop", "Work", -2, doneDaysAgo = 2),
        SampleTask("Water the plants", "Personal", 0, doneDaysAgo = 0),
        SampleTask("Return the library books", "Errands", -3, doneDaysAgo = 3),
        SampleTask("Watch the lecture on data structures", "Learning", -1, doneDaysAgo = 0),
    )

    /** The sample tasks as rows for the given [today] (epoch day); [categoryIds] maps names to ids. */
    fun build(today: Long, categoryIds: Map<String, Long>): List<Task> = tasks.map {
        Task(
            title = it.title,
            dueDay = today + it.dayOffset,
            categoryId = categoryIds[it.category],
            done = it.doneDaysAgo != null,
            completedDay = it.doneDaysAgo?.let { ago -> today - ago },
        )
    }
}
