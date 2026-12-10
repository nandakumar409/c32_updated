package com.classroom32.app.feature.teacher

import com.classroom32.app.integration.ai.TeacherAction

data class TeacherContext(
    val topicName: String?,
    val todayTasks: Int,
    val missedTasks: Int,
    val dueRecall: Int,
    val accuracy: Double?
)

/**
 * The offline teacher. It is deterministic and works in every build. It teases only about missed actions,
 * never about a person's intelligence, identity or worth. "Reduce sarcasm" removes the teasing entirely.
 */
object ScriptedTeacher {
    fun reply(action: TeacherAction, ctx: TeacherContext, strictness: Int, reduceSarcasm: Boolean): String {
        val strict = strictness.coerceIn(1, 5)
        val tease = !reduceSarcasm && strict >= 3
        return when (action) {
            TeacherAction.GET_TODAY_PLAN -> {
                val base = if (ctx.todayTasks == 0) "Nothing is scheduled today. Open the Planner and generate a plan."
                else "You have ${ctx.todayTasks} study block(s) today. Start with the first one."
                base + missedLine(ctx, tease)
            }
            TeacherAction.EXPLAIN_TOPIC -> {
                val t = ctx.topicName ?: "this topic"
                "Let's work through $t. Write down what you already know about it in three lines, then take a short quiz on it. " +
                    "For a full explanation, use a textbook or your course, and check this app's answers against them."
            }
            TeacherAction.ASK_RECALL -> {
                val t = ctx.topicName ?: "your last topic"
                "Close your notes. In your own words, list the key points of $t. Then open Recall and rate how it went, honestly."
            }
            TeacherAction.EVALUATE_PRACTICE -> {
                val acc = ctx.accuracy
                if (acc == null) "No answers to evaluate yet. Take a quiz first."
                else if (acc >= 0.8) "Accuracy is ${(acc * 100).toInt()}%. Good. Now check whether you can still answer after a day."
                else "Accuracy is ${(acc * 100).toInt()}%. Review the explanations for the questions you missed, then retry them tomorrow."
            }
            TeacherAction.PROPOSE_PLAN ->
                "Open the Planner, check your study days and weekly hours, and press Generate plan. You can edit it by marking blocks as missed."
            TeacherAction.SUGGEST_RECOVERY -> {
                if (ctx.missedTasks == 0) "No missed blocks. Keep the pace."
                else "You missed ${ctx.missedTasks} block(s). Regenerate the plan so they move forward. Do one short block now instead of waiting for a perfect time."
            }
            TeacherAction.SHOW_REPORT ->
                "Open Reports for today's completion and accuracy. Numbers shown as N/A mean there is not enough data yet." + missedLine(ctx, tease)
            TeacherAction.OPEN_RESOURCE_REQUEST ->
                "Learning links are not part of this build yet."
        } + if (ctx.dueRecall > 0 && action != TeacherAction.ASK_RECALL) " ${ctx.dueRecall} recall item(s) are due." else ""
    }

    /** Accountability mode: states what is outstanding. Teases only about missed actions, and only if allowed. */
    fun accountability(ctx: TeacherContext, strictness: Int, reduceSarcasm: Boolean): String {
        val tease = !reduceSarcasm && strictness >= 3
        val parts = ArrayList<String>()
        if (ctx.missedTasks > 0) parts.add("${ctx.missedTasks} study block(s) are marked missed.")
        if (ctx.dueRecall > 0) parts.add("${ctx.dueRecall} recall item(s) are due.")
        if (ctx.todayTasks > 0) parts.add("${ctx.todayTasks} block(s) are scheduled today.")
        if (parts.isEmpty()) return "Nothing is overdue. Good. Keep the register clean."
        val tail = if (tease && ctx.missedTasks > 0) " Homework does not do itself, so pick one block and start it now." else " Pick one and start it now."
        return parts.joinToString(" ") + tail
    }

    /** Encouragement mode: kind and specific, never about a person's worth. */
    fun encouragement(ctx: TeacherContext): String {
        val acc = ctx.accuracy
        return when {
            acc != null && acc >= 0.7 -> "Your recent accuracy is ${(acc * 100).toInt()}%. That is solid work. Keep the same routine."
            ctx.missedTasks > 0 -> "Missing a block is fixable. Regenerate the plan and finish one short block today."
            else -> "Showing up is the hard part. Open today's first block and give it twenty minutes."
        }
    }

    private fun missedLine(ctx: TeacherContext, tease: Boolean): String = when {
        ctx.missedTasks <= 0 -> ""
        tease -> " The ${ctx.missedTasks} missed block(s) are still waiting, and they will not finish themselves."
        else -> " You have ${ctx.missedTasks} missed block(s). Plan a time to catch up."
    }
}
