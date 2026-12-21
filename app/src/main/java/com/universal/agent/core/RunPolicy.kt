package com.universal.agent.core

import org.json.JSONArray
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Counts provider calls including retries. It cannot block task execution. */
internal class ProviderCallCounter : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<ProviderCallCounter>
    private val count = java.util.concurrent.atomic.AtomicInteger()
    val used get() = count.get()
    fun record() { count.incrementAndGet() }
}

/** Resolve the graph before review. The resulting order is what the critic and user approve.
 * Bare sequential plans retain their original order. No parallel device mutations. */
internal object PlanDependencies {
    // A repair may echo an exact prefix of the pending queue. Reject other overlaps
    // so the planner can explicitly revise the entire remainder under review.
    fun repair(patch: List<LightStep>, pending: List<LightStep>): List<LightStep>? {
        if (patch.isEmpty()) return null
        val overlap = (minOf(patch.size, pending.size) downTo 0)
            .first { patch.takeLast(it) == pending.take(it) }
        val replacement = patch.dropLast(overlap)
        if (replacement.isEmpty() || replacement.any { it in pending }) return null
        return replacement + pending
    }

    fun order(items: JSONArray, steps: List<LightStep>): List<LightStep>? {
        if (items.length() != steps.size || steps.isEmpty()) return null
        val producers = mutableMapOf<String, Int>()
        steps.forEachIndexed { i, step ->
            if (step is LightStep.Document && producers.put(step.filename, i) != null) return null
        }
        val needs = steps.indices.map { i ->
            val node = items.getJSONObject(i)
            val deps = mutableSetOf<Int>()
            if (node.has("dependsOn")) {
                val refs = node.optJSONArray("dependsOn") ?: return null
                if (refs.length() > steps.size) return null
                for (n in 0 until refs.length()) {
                    val id = refs.opt(n) as? Int ?: return null
                    if (id !in steps.indices || id == i) return null
                    deps.add(id)
                }
            }
            val input = (steps[i] as? LightStep.Ai)?.inputFile
            if (input != null) producers[input]?.let(deps::add) // recovery can reference a prior file
            deps
        }
        val done = linkedSetOf<Int>()
        while (done.size < steps.size) {
            val available = steps.indices.firstOrNull { it !in done && done.containsAll(needs[it]) } ?: return null
            done.add(available)
        }
        return done.map(steps::get)
    }

    fun validInputs(steps: List<LightStep>, existing: Set<String>): Boolean {
        val known = existing.toMutableSet()
        for (step in steps) when (step) {
            is LightStep.Document -> if (!known.add(step.filename)) return false
            is LightStep.Ai -> if (step.inputFile != null && step.inputFile !in known) return false
            else -> Unit
        }
        return true
    }
}
