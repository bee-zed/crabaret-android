package com.crabaret.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** Finding the right film or series by hand, for administrators. It lives as long as its pages, so what was typed is still there when one comes back. [from]: the page it began on */
class Finding(val item: Item, val from: DetailsPage) {
    val series = item.type == "Series"; val work = Work(); val typed = mutableStateMapOf("name" to item.name)
    /** Where the film lies: its name there often says more than the wrong title does */
    var file by mutableStateOf("")
    var found by mutableStateOf<List<JSONObject>>(emptyList())
    var pictures by mutableStateOf(true); val saving = Work()
    /** What the folder's own files say, which stays as it is */
    var own by mutableStateOf("")
}
/** Three steps: what to look for; the results; and the [chosen] one, before it is saved */
class IdentifyPage(val search: Finding, val results: Boolean = false, val chosen: JSONObject? = null) : Page()

/** The server gives up sooner. This is for a connection that hangs. */
private const val LONGEST = 60_000
private val owned = mapOf("Name" to "title", "Year" to "year", "Overview" to "description", "Genres" to "genres", "People" to "people", "Poster" to "poster", "Backdrop" to "background picture", "Logo" to "logo")
private fun number(o: JSONObject, k: String) = o.optJSONObject("ProviderIds")?.text(k).orEmpty()

@Composable
fun Identify(p: IdentifyPage, nav: Nav) { val s = p.search
    Column(Modifier.fillMaxSize().imePadding()) {
        Bar(if (p.chosen != null) "Is this right?" else if (p.results) "Results" else "Identify", nav)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Ui.side, end = Ui.side, bottom = 32.dp)) { Column(Modifier.widthIn(max = FORM)) {
            if (p.chosen != null) Chosen(s, p.chosen, p, nav) else if (p.results) Results(s, nav) else Form(s, p, nav)
        } }
    }
}

@Composable
private fun Form(s: Finding, p: IdentifyPage, nav: Nav) {
    LaunchedEffect(Unit) { if (s.file.isEmpty()) try { s.file = Server.get("/Items/${s.item.id}?userId=${Server.userId}").text("Path").trimEnd('/', '\\').split('/', '\\').last() } catch (_: IOException) {} catch (_: JSONException) {} }
    Text("Look for the right ${if (s.series) "series" else "film"} by its name, or by its number at TheMovieDb or IMDb.", color = Ui.muted)
    if (s.file.isNotEmpty()) Text("${if (s.series) "Folder" else "File"}: ${s.file}", Modifier.padding(top = 10.dp), 14.sp, color = Ui.faint, leading = 1.35f)
    val t = s.typed
    Input("Name", t["name"].orEmpty(), last = false) { t["name"] = it.take(200) }
    Input("Year", t["year"].orEmpty(), "Can stay empty.", KeyboardType.Number, last = false) { t["year"] = it.filter(Char::isDigit).take(4) }
    Input("TheMovieDb number", t["tmdb"].orEmpty(), keys = KeyboardType.Number, last = false) { t["tmdb"] = it.trim().take(20) }
    Input("IMDb number", t["imdb"].orEmpty(), "For example tt0123456.", KeyboardType.Ascii) { t["imdb"] = it.trim().take(20) }
    Ended(s.work)
    Save(s.work, "Search", busy = "Searching") {
        val name = t["name"].orEmpty().trim(); val ids = JSONObject(); t["tmdb"].orEmpty().takeIf { it.isNotEmpty() }?.let { ids.put("Tmdb", it) }; t["imdb"].orEmpty().takeIf { it.isNotEmpty() }?.let { ids.put("Imdb", it) }
        if (name.isEmpty() && ids.length() == 0) return@Save s.work.say("Enter a name or a number.")
        val ask = JSONObject().put("Name", name).put("ProviderIds", ids); t["year"].orEmpty().toIntOrNull()?.let { ask.put("Year", it) }
        s.work.go("") {
            val all = try { JSONArray(Server.post("/Items/RemoteSearch/${if (s.series) "Series" else "Movie"}", JSONObject().put("SearchInfo", ask).put("ItemId", s.item.id), LONGEST)).objects() }
                catch (e: ServerError) { if (e.code != 404 && e.code != 405) throw e; s.work.say("This server cannot identify ${if (s.series) "series" else "films"} yet."); return@go "" }
            if (all.isEmpty()) s.work.say("Nothing found. Try another name, or a number.")
            // Not when the person has gone elsewhere meanwhile
            else { s.found = all; if (nav.page === p) nav.open(IdentifyPage(s, true)) }
            ""
        }
    }
}

@Composable
private fun Results(s: Finding, nav: Nav) {
    Text("Choose the right one.", Modifier.padding(bottom = 8.dp), color = Ui.muted)
    s.found.forEach { o -> Result(o, 72, Modifier.tap { s.saving.said = null; nav.open(IdentifyPage(s, chosen = o)) }) }
    Spacer(Modifier.height(16.dp)); Button("Search again", Modifier.broad(), Icons.search, main = false) { nav.back() }
}
@Composable
private fun Result(o: JSONObject, width: Int, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
    Box(Modifier.width(width.dp).aspectRatio(2f / 3).clip(Ui.media).background(Ui.raised)) { Picture(o.text("ImageUrl").ifEmpty { null }, Modifier.fillMaxSize()) { Icon(Icons.play, 24.dp, Ui.faint) } }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) { Text(o.text("Name"), weight = 600, lines = 3, leading = 1.3f); val y = o.optInt("ProductionYear"); Text(if (y > 0) "$y" else "Year not known", size = 14.sp, color = Ui.muted)
        val n = number(o, "Tmdb"); if (n.isNotEmpty()) Text("TheMovieDb $n", size = 13.sp, color = Ui.faint)
        val w = o.text("Overview"); if (w.isNotEmpty()) Text(w, Modifier.padding(top = 4.dp), 13.sp, color = Ui.muted, lines = 3, leading = 1.35f) }
}

@Composable
private fun Chosen(s: Finding, o: JSONObject, p: IdentifyPage, nav: Nav) {
    LaunchedEffect(Unit) { try { val w = Server.get("/Crabaret/Own/${s.item.id}"); val a = w.optJSONArray("Fields"); val names = (0 until (a?.length() ?: 0)).map { owned[a!!.optString(it)] ?: a.optString(it) }
        s.own = listOfNotNull("These come from your own files and stay as they are: ${names.joinToString(", ")}.".takeIf { names.isNotEmpty() }, "Some seasons or episodes have details of their own, which stay too.".takeIf { w.optBoolean("Below") }).joinToString(" ")
    } catch (_: IOException) {} catch (_: JSONException) {} }     // Not a Crabaret server, or an older one
    Result(o, 116)
    Text("“${s.item.name}” gets the details of this title.", Modifier.padding(top = 12.dp), color = Ui.muted, leading = 1.4f)
    Rows(Modifier.padding(top = 14.dp)) { Toggle("Replace the pictures", "When this is off, the pictures it has now stay.", s.pictures) { s.pictures = it } }
    if (s.own.isNotEmpty()) Note(s.own)
    Ended(s.saving)
    Save(s.saving, "Use this one") { s.saving.go("") {
        try { Server.post("/Items/RemoteSearch/Apply/${s.item.id}?replaceAllImages=${s.pictures}", o, LONGEST) }
        // The answer may have been lost although the server did it
        catch (e: IOException) { val n = number(o, "Tmdb"); if (e is ServerError || n.isEmpty() || number(Server.get("/Items/${s.item.id}?userId=${Server.userId}&fields=ProviderIds"), "Tmdb") != n) throw e }
        Server.changes++; s.from.said = if (s.series) "The new details are saved. Seasons and episodes follow in a moment." else "The new details are saved."
        // Some servers fetch the rest only after they have answered
        always.launch(Dispatchers.Main) { delay(6000); Server.changes++ }
        if (nav.page === p) nav.close { it is IdentifyPage }
        ""
    } }
}
