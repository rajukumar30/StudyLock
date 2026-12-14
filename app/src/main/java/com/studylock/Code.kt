package com.studylock

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Calendar

fun startOfDay(): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis / 1000
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/** platform: LC (LeetCode), CF (Codeforces), AC (AtCoder). A solve counts if it happened on/after [since]. */
data class CodeTask(val platform: String, val key: String, val title: String, val since: Long, val solved: Boolean) {
    val id get() = "$platform:$key"
    val label get() = "[$platform] $title"
    val url: String
        get() = when (platform) {
            "LC" -> "https://leetcode.com/problems/$key/"
            "CF" -> key.split("/").let { "https://codeforces.com/problemset/problem/${it[0]}/${it[1]}" }
            else -> "https://atcoder.jp/contests/${key.substringBeforeLast('_')}/tasks/$key"
        }

    fun toJson(): JSONObject = JSONObject().put("p", platform).put("k", key).put("t", title).put("s", since).put("d", solved)

    companion object {
        fun fromJson(o: JSONObject) = CodeTask(o.getString("p"), o.getString("k"), o.getString("t"), o.getLong("s"), o.optBoolean("d"))

        fun parseUrl(raw: String): CodeTask? {
            val u = raw.trim()
            Regex("leetcode\\.(?:com|cn)/problems/([a-z0-9-]+)").find(u)?.let {
                val s = it.groupValues[1]
                return CodeTask("LC", s, s.replace('-', ' '), startOfDay(), false)
            }
            Regex("codeforces\\.com/problemset/problem/(\\d+)/([A-Za-z0-9]+)").find(u)?.let {
                return CodeTask("CF", "${it.groupValues[1]}/${it.groupValues[2].uppercase()}", "CF ${it.groupValues[1]}${it.groupValues[2].uppercase()}", startOfDay(), false)
            }
            Regex("codeforces\\.com/contest/(\\d+)/problem/([A-Za-z0-9]+)").find(u)?.let {
                return CodeTask("CF", "${it.groupValues[1]}/${it.groupValues[2].uppercase()}", "CF ${it.groupValues[1]}${it.groupValues[2].uppercase()}", startOfDay(), false)
            }
            Regex("atcoder\\.jp/contests/[a-z0-9_-]+/tasks/([a-z0-9_]+)").find(u)?.let {
                return CodeTask("AC", it.groupValues[1], it.groupValues[1], startOfDay(), false)
            }
            return null
        }
    }
}

/** Asks each platform's public data whether you got "Accepted" on the pending problems. No AI involved. */
object Checker {
    fun check(p: Prefs): String {
        val pending = p.codeTasks().filter { !it.solved }
        if (pending.isEmpty()) return "No pending code problems."
        val solved = mutableSetOf<String>()
        val notes = mutableListOf<String>()
        for (plat in listOf("CF", "LC", "AC")) {
            val ts = pending.filter { it.platform == plat }
            if (ts.isEmpty()) continue
            try {
                val ac = when (plat) {
                    "CF" -> cfAccepted(p.cfUser)
                    "LC" -> lcAccepted(p.lcUser)
                    else -> acAccepted(p.acUser, ts.minOf { it.since })
                }
                ts.filter { (ac[it.key] ?: 0L) >= it.since }.forEach { solved.add(it.id) }
            } catch (e: Exception) {
                notes.add("$plat: ${e.message}")
            }
        }
        p.markSolved(solved)
        val left = p.codeTasks().count { !it.solved }
        return "Verified ${solved.size} new solve(s), $left left." + notes.joinToString("") { "\n$it" }
    }

    private fun need(name: String, v: String): String {
        if (v.isBlank()) throw IllegalStateException("set your $name username first")
        return v.trim()
    }

    private fun cfAccepted(user: String): Map<String, Long> {
        val u = need("Codeforces", user)
        val j = JSONObject(Net.get("https://codeforces.com/api/user.status?handle=${enc(u)}&from=1&count=500"))
        if (j.optString("status") != "OK") throw IllegalStateException(j.optString("comment", "Codeforces error"))
        val a = j.getJSONArray("result")
        val m = HashMap<String, Long>()
        for (i in 0 until a.length()) {
            val s = a.getJSONObject(i)
            if (s.optString("verdict") != "OK") continue
            val pr = s.getJSONObject("problem")
            val key = "${pr.optInt("contestId")}/${pr.optString("index")}"
            m[key] = maxOf(m[key] ?: 0L, s.getLong("creationTimeSeconds"))
        }
        return m
    }

    private fun lcAccepted(user: String): Map<String, Long> {
        val u = need("LeetCode", user)
        val body = JSONObject()
            .put("query", "query r(\$username: String!, \$limit: Int!) { recentAcSubmissionList(username: \$username, limit: \$limit) { titleSlug timestamp } }")
            .put("variables", JSONObject().put("username", u).put("limit", 50))
        val j = JSONObject(Net.postJson("https://leetcode.com/graphql", body.toString()))
        val a = j.getJSONObject("data").optJSONArray("recentAcSubmissionList") ?: throw IllegalStateException("user not found")
        val m = HashMap<String, Long>()
        for (i in 0 until a.length()) {
            val s = a.getJSONObject(i)
            val slug = s.getString("titleSlug")
            m[slug] = maxOf(m[slug] ?: 0L, s.getString("timestamp").toLong())
        }
        return m
    }

    private fun acAccepted(user: String, from: Long): Map<String, Long> {
        val u = need("AtCoder", user)
        val a = JSONArray(Net.get("https://kenkoooo.com/atcoder/atcoder-api/v3/user/submissions?user=${enc(u)}&from_second=$from"))
        val m = HashMap<String, Long>()
        for (i in 0 until a.length()) {
            val s = a.getJSONObject(i)
            if (s.optString("result") != "AC") continue
            val k = s.getString("problem_id")
            m[k] = maxOf(m[k] ?: 0L, s.getLong("epoch_second"))
        }
        return m
    }
}

data class Topic(val name: String, val keys: List<String>, val cf: String?, val lc: String?)
data class Found(val topic: String, val text: String, val tasks: List<CodeTask>)

/** Video title / topic text -> topic (plain keyword match) -> real problems with that tag. */
object Suggest {
    val topics = listOf(
        Topic("Dynamic programming", listOf("dynamic programming", "dp", "knapsack", "memoization", "tabulation"), "dp", "dynamic-programming"),
        Topic("Binary search", listOf("binary search", "bisect"), "binary search", "binary-search"),
        Topic("Two pointers / sliding window", listOf("two pointer", "two pointers", "sliding window"), "two pointers", "two-pointers"),
        Topic("Greedy", listOf("greedy"), "greedy", "greedy"),
        Topic("Graphs", listOf("graph", "graphs", "bfs", "dfs", "dijkstra", "shortest path", "topological sort"), "graphs", "graph"),
        Topic("Trees", listOf("tree", "trees", "binary tree", "bst", "binary search tree"), "trees", "tree"),
        Topic("Linked list", listOf("linked list"), "data structures", "linked-list"),
        Topic("Stack / queue", listOf("stack", "queue", "monotonic"), "data structures", "stack"),
        Topic("Heap", listOf("heap", "priority queue"), "data structures", "heap-priority-queue"),
        Topic("Hashing", listOf("hash", "hashing", "hash map", "hashmap"), "hashing", "hash-table"),
        Topic("Sorting", listOf("sorting", "sort", "merge sort", "quick sort"), "sortings", "sorting"),
        Topic("Recursion / backtracking", listOf("recursion", "backtracking", "permutations", "subsets"), "brute force", "backtracking"),
        Topic("Strings", listOf("string", "strings", "palindrome", "kmp"), "strings", "string"),
        Topic("Math / number theory", listOf("math", "number theory", "gcd", "prime", "primes", "sieve", "modular"), "math", "math"),
        Topic("Bit manipulation", listOf("bit manipulation", "bitmask", "bits", "xor"), "bitmasks", "bit-manipulation"),
        Topic("Union find", listOf("union find", "dsu", "disjoint set"), "dsu", "union-find"),
        Topic("Trie", listOf("trie"), "strings", "trie"),
        Topic("Arrays", listOf("array", "arrays", "prefix sum"), "implementation", "array")
    )

    fun detect(text: String): List<Topic> {
        val t = text.lowercase()
        return topics.filter { tp -> tp.keys.any { k -> Regex("\\b" + Regex.escape(k) + "\\b").containsMatchIn(t) } }
    }

    private fun videoTitle(url: String): String =
        JSONObject(Net.get("https://www.youtube.com/oembed?url=${enc(url)}&format=json")).getString("title")

    /** level: 0 easy, 1 medium, 2 hard */
    fun find(input: String, level: Int, exclude: Set<String>): Found {
        val text = if (input.trim().startsWith("http")) videoTitle(input.trim()) else input.trim()
        val topic = detect(text).firstOrNull()
            ?: throw IllegalStateException("No topic recognised in \"$text\". Type a topic instead, e.g. binary search.")
        val out = mutableListOf<CodeTask>()
        val errs = mutableListOf<String>()
        try { cfPick(topic, level, exclude)?.let { out.add(it) } } catch (e: Exception) { errs.add("Codeforces: ${e.message}") }
        try { lcPick(topic, level, exclude)?.let { out.add(it) } } catch (e: Exception) { errs.add("LeetCode: ${e.message}") }
        if (out.isEmpty()) throw IllegalStateException(errs.joinToString("\n").ifEmpty { "No problems found for ${topic.name}" })
        return Found(topic.name, text, out)
    }

    private fun cfPick(t: Topic, level: Int, exclude: Set<String>): CodeTask? {
        val tag = t.cf ?: return null
        val range = listOf(800..1200, 1300..1700, 1800..2200)[level]
        val arr = JSONObject(Net.get("https://codeforces.com/api/problemset.problems?tags=${enc(tag)}"))
            .getJSONObject("result").getJSONArray("problems")
        val pick = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.has("rating") && it.getInt("rating") in range && "CF:${it.optInt("contestId")}/${it.getString("index")}" !in exclude }
            .randomOrNull() ?: return null
        return CodeTask("CF", "${pick.getInt("contestId")}/${pick.getString("index")}", "${pick.getString("name")} (${pick.getInt("rating")})", startOfDay(), false)
    }

    private fun lcPick(t: Topic, level: Int, exclude: Set<String>): CodeTask? {
        val tag = t.lc ?: return null
        val diff = listOf("EASY", "MEDIUM", "HARD")[level]
        val body = JSONObject()
            .put("query", "query q(\$categorySlug: String, \$limit: Int, \$skip: Int, \$filters: QuestionListFilterInput) { problemsetQuestionList: questionList(categorySlug: \$categorySlug, limit: \$limit, skip: \$skip, filters: \$filters) { questions: data { titleSlug title isPaidOnly } } }")
            .put("variables", JSONObject().put("categorySlug", "").put("limit", 50).put("skip", 0)
                .put("filters", JSONObject().put("tags", JSONArray().put(tag)).put("difficulty", diff)))
        val arr = JSONObject(Net.postJson("https://leetcode.com/graphql", body.toString()))
            .getJSONObject("data").getJSONObject("problemsetQuestionList").getJSONArray("questions")
        val pick = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { !it.optBoolean("isPaidOnly") && "LC:${it.getString("titleSlug")}" !in exclude }
            .randomOrNull() ?: return null
        return CodeTask("LC", pick.getString("titleSlug"), "${pick.getString("title")} (${diff.lowercase()})", startOfDay(), false)
    }
}
