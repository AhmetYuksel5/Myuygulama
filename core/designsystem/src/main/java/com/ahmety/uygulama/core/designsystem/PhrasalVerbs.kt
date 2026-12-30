package com.ahmety.uygulama.core.designsystem

/**
 * İngilizce öbek fiiller (kullanıcı 2026-12-30: "give'e tıkladığım zaman tamamlayıcısı varsa ikisi
 * birlikte işaretlensin"). İnternetsiz: dokunuş anında karar veriliyor. Listede yalnız anlamı
 * kelimelerinden çıkmayanlar var; "look at" gibi düz edatlar kelimeyi boşuna uzatırdı.
 */
private val PHRASAL: Map<String, Set<String>> = """
act: up, out
add: up, up to
allow: for
ask: out, around
back: up, down, off, out, out of, away
bail: out
bear: out, with, up
beat: up
black: out
blow: up, out, over, away, off
boil: down to, over
break: down, up, in, into, out, off, away, through, out of, up with
bring: up, about, back, down, in, off, on, out, round, around, along, forward
brush: up on, off, aside, up
build: up
bump: into
burn: out, down, up
burst: into, out
call: off, back, for, in, on, up, out
calm: down
care: for
carry: on, out, off, over, through, away, on with
catch: up, on, up with, up on, out
cater: to, for
check: in, out, up on, out of, into, over
cheer: up, on
chip: in
chop: down, up
clean: up, out
clear: up, out, off
close: down, in on, off, in
come: about, across, along, apart, around, back, by, down with, forward, from, in, into, off, on, out, over, round, through, to, up, up with, up against, down to, out with, down
count: on, in, out
cover: up
crack: down on, up
creep: up on
cross: out, off
cut: back, down, off, out, in, back on, down on, through, up
deal: with
die: out, down, off, away
dig: up, into, in
dispose: of
do: away with, up, without, over
doze: off
drag: on, out
draw: up, out, on, back, in
dress: up
drift: off, apart
drop: by, in, off, out, out of, in on
dry: up, out, off
dwell: on
ease: off, up
eat: out, up, away at
end: up, in, up with
face: up to
fade: away, out
fall: apart, back on, behind, for, out, through, over, down, off, back, out with, in with
fed: up with, up
figure: out
fill: in, out, up, in for
find: out
finish: off, up
fit: in, into, in with
fix: up
flick: through
fool: around
freak: out
gear: up
get: across, ahead, along, along with, around, around to, away, away with, back, back at, by, down, down to, in, into, off, on, on with, out, out of, over, over with, rid of, through, to, together, up, up to, back to, behind, going
give: away, back, in, off, out, up, up on, in to, way to
go: about, after, against, ahead, along with, around, away, back on, by, down, for, in for, into, off, on, out, over, through, through with, under, up, with, without, ahead with, back
grow: up, out of, apart, on
hand: in, out, over, down, back
hang: on, out, up, around, out with, on to, up on
head: for, off, out
heat: up
help: out
hit: on, back, it off
hold: back, on, up, out, off, down, on to, together, over
hook: up
hurry: up
iron: out
jot: down
keep: away, back, down, from, off, on, out, up, up with, out of, to, at
kick: off, out, in
knock: down, out, off, over, back
lay: off, out, down, into
lead: to, on, up to
leave: behind, out, off
let: down, in, off, out, go of, on, up
lie: down, ahead, behind
light: up
line: up
live: up to, on, with, up, down, through
lock: in, out, up
log: in, out, on, off
long: for
look: after, ahead, around, back, back on, down on, for, forward to, into, out, out for, over, through, to, up, up to, on, in on
lose: out, out on
make: for, of, off with, out, up, up for, do with, into, up with
mark: down, up
mess: up, around, with
miss: out, out on
mix: up
mop: up
move: in, on, out, in with, on to, away
narrow: down
nod: off
open: up
opt: for, out, out of, in
own: up, up to
pass: away, by, on, out, up, over, down, for, around
pay: back, off, for, out, up
phase: out, in
pick: on, out, up, at, up on
pile: up
pin: down
play: along, around, down, up, with
plug: in
point: out, to
polish: off
pop: up, in, out
pour: out
print: out
pull: apart, down, in, off, out, over, through, together, up, out of
push: around, on, back, through, for
put: across, aside, away, back, by, down, forward, in, off, on, out, through, together, up, up with, down to, up to
rat: on
read: out, up on
rely: on
result: in, from
ring: up, back
rip: off, up
roll: out, over, up
root: for, out
rule: out
run: across, after, against, around, away, away with, down, into, off, out, out of, over, through, up, up against, by
rush: into
save: up
screw: up
see: off, through, to, about, out
sell: out, off
send: for, off, out, back
set: about, apart, aside, back, down, off, out, up, in, forth
settle: down, for, in, on, up
shake: off, up
show: off, up, around
shut: down, up, off, out, in
sign: up, in, out, up for, off
sink: in
sit: back, down, up, through, in on, out
size: up
sleep: in, over, on
slip: up, away
slow: down
snap: out of, up, at
sort: out
speak: up, out, for
speed: up
spell: out
split: up
spring: up
stand: by, for, in for, out, up, up for, up to, down, back
start: off, out, over, up
stay: up, in, out, away from, on
stem: from
step: down, in, up, aside, back
stick: around, out, to, up for, with, by, up
stir: up
stock: up, up on
stop: by, over, off
storm: out
straighten: out
sum: up
switch: off, on, over
take: aback, after, apart, away, back, down, in, off, on, out, over, to, up, up on, out on, care of, part in, place
talk: into, out of, over, back, down to, through
tear: apart, down, up, off, away
tell: apart, off, on
think: over, through, up, ahead, back
throw: away, out, up, in, off
tidy: up
tie: up, in with, down
tire: out
top: up
touch: down, on, up
track: down
trade: in
trick: into
trip: up, over
try: on, out, out for
turn: around, away, back, down, in, into, off, on, out, over, to, up, against
usher: in
wait: on, up, for
wake: up, up to
walk: out, out on, away, away from
warm: up, up to
wash: up, away, out
watch: out, out for, over
wear: off, out, down
weed: out
weigh: up, in, down
wind: up, down
wipe: out, off
work: out, on, up, off, through, around
wrap: up
write: down, off, up, out
zero: in on
""".trim().lines().associate { line ->
    line.substringBefore(':').trim() to line.substringAfter(':').split(',').map { it.trim() }.toSet()
}

/** Kurala uymayan çekimler → yalın hâl. */
private val IRREGULAR: Map<String, String> = """
bear bore borne born; beat beaten; blow blew blown; break broke broken; bring brought; build built; burn burnt
burst; catch caught; come came; creep crept; deal dealt; dig dug; do does did done; draw drew drawn; eat ate eaten
fall fell fallen; feed fed; find found; get got gotten; give gave given; go goes went gone; grow grew grown
hang hung; hold held; keep kept; lay laid; lead led; leave left; lie lay lain lying; light lit; lose lost; make made
pay paid; read; ring rang rung; run ran; see saw seen; sell sold; send sent; shake shook shaken; show shown
shut; sink sank sunk; sit sat; sleep slept; speak spoke spoken; speed sped; spell spelt; spring sprang sprung
stand stood; stick stuck; take took taken; tear tore torn; tell told; think thought; throw threw thrown; tie tying; die dying
wake woke woken; wear wore worn; wind wound; write wrote written; swear swore sworn
""".trim().split(';', '\n').flatMap { group ->
    val forms = group.trim().split(' ')
    forms.drop(1).map { it to forms.first() }
}.toMap()

/** Fiille tamamlayıcısının arasına girebilenler ("give it up"). Uzun nesneler alınmıyor: seçim cümleye dönerdi. */
private val PRONOUNS = setOf("it", "him", "her", "them", "me", "us", "you", "this", "that", "myself", "yourself", "himself", "herself", "itself", "themselves", "ourselves")

/** Kelimenin olabilecek yalın hâlleri; listede olmayanın zararı yok. */
private fun bases(word: String): List<String> = buildList {
    add(word)
    IRREGULAR[word]?.let(::add)
    fun stem(s: String) {
        add(s)
        add(s + "e")
        // "stopped" → "stop", "running" → "run".
        if (s.length > 2 && s[s.length - 1] == s[s.length - 2]) add(s.dropLast(1))
    }
    when {
        word.endsWith("ies") || word.endsWith("ied") -> add(word.dropLast(3) + "y")
        word.endsWith("ing") -> stem(word.dropLast(3))
        word.endsWith("ed") -> stem(word.dropLast(2))
        word.endsWith("es") -> {
            add(word.dropLast(2))
            add(word.dropLast(1))
        }
        word.endsWith("s") -> add(word.dropLast(1))
    }
}

private const val BEFORE = 4
private const val AFTER = 4

/**
 * [word] bir öbek fiilin fiili ya da tamamlayıcısıysa öbeğin tamamı, değilse null.
 * Fiile de tamamlayıcısına da dokunulabiliyor; araya noktalama girdiyse öbek sayılmıyor.
 */
fun phrasalRangeAt(text: String, word: IntRange): IntRange? {
    fun plainGap(from: Int, to: Int) = from < to && (from until to).all { text[it].isWhitespace() }
    val tokens = ArrayDeque<IntRange>().apply { add(word) }
    var at = 0
    while (at < BEFORE) {
        val first = tokens.first().first
        var i = first - 1
        while (i >= 0 && text[i].isWhitespace()) i--
        val prev = if (i >= 0) wordRangeAt(text, i) else null
        if (prev == null || prev.last != i || !plainGap(prev.last + 1, first)) break
        tokens.addFirst(prev)
        at++
    }
    repeat(AFTER) {
        val end = tokens.last().last + 1
        var i = end
        while (i < text.length && text[i].isWhitespace()) i++
        val next = if (i < text.length) wordRangeAt(text, i) else null
        if (next == null || next.first != i || !plainGap(end, next.first)) return@repeat
        tokens.addLast(next)
    }
    val words = tokens.map { text.substring(it.first, it.last + 1).lowercase(java.util.Locale.ENGLISH) }

    var best: IntRange? = null
    for (v in 0..at) {
        val endings = bases(words[v]).mapNotNull { PHRASAL[it] }.flatten()
        for (ending in endings) {
            val parts = ending.split(' ')
            val gap = when {
                words.subList(v + 1, words.size).take(parts.size) == parts -> 0
                words.getOrNull(v + 1) in PRONOUNS && words.drop(v + 2).take(parts.size) == parts -> 1
                else -> continue
            }
            val last = v + gap + parts.size
            // Araya giren zamire dokunan öbeği değil zamiri istiyor.
            if (at > last || (gap == 1 && at == v + 1)) continue
            val length = last - v
            if (best == null || length > best.last - best.first) best = v..last
        }
    }
    return best?.let { tokens[it.first].first..tokens[it.last].last }
}

/** Kelimelere ayrılmış metinde (taranmış sayfa) aynı arama; [at] dokunulan kelimenin sırası. */
fun phrasalWordsAt(words: List<String>, at: Int): IntRange? {
    if (at !in words.indices) return null
    val from = (at - BEFORE).coerceAtLeast(0)
    val part = words.subList(from, (at + AFTER + 1).coerceAtMost(words.size))
    val starts = part.runningFold(0) { pos, w -> pos + w.length + 1 }
    val text = part.joinToString(" ")
    val mine = starts[at - from]
    val word = wordNear(text, mine, preferNext = true)?.takeIf { it.first < mine + words[at].length } ?: return null
    val range = phrasalRangeAt(text, word) ?: return null
    fun indexOf(offset: Int) = from + part.indices.last { starts[it] <= offset }
    return indexOf(range.first)..indexOf(range.last)
}
