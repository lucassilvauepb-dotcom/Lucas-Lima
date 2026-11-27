package com.cinelume.iptv
import com.cinelume.iptv.data.remote.*
import com.cinelume.iptv.domain.model.*
class Stage7MovieVersionsTest {
 @org.junit.Test fun aspectCycleReturnsToOriginal() {
  val original = com.cinelume.iptv.player.AspectRatioMode.FIT
  var current = original
  val visited = mutableSetOf(current)
  repeat(4) { current = current.next(); visited += current }
  check(visited.size == 5)
  check(current.next() == original)
 }
 @org.junit.Test fun groupsVersionsAndKeepsDifferentYearsSeparate() {
 fun entry(t:String, n:Int, cat:String="Filmes | Ação")=RawCatalogEntry(t,cat,"https://example.org/movie/test/$n.mp4",explicitType=MediaType.MOVIE)
 val rows=listOf(entry("Missão Limite (2025) [4K]",1),entry("Missão Limite (2025) (Full-HD)",2,"Filmes | 4K"),entry("Missão Limite (2025) [HD]",3),entry("Missão Limite (2025) [FHD] [L]",4,"Filmes | Dublado"))
 val item=CatalogGrouper.groupEntries("test",rows).single()
 check(item.variants.size==4)
 check(item.variants.map{it.streamUrl}.toSet()==rows.map{it.streamUrl}.toSet())
 check(item.variants.single{it.streamUrl==rows[1].streamUrl}.quality==VideoQuality.FULL_HD)
 val subtitled = item.variants.single{it.audioType == AudioType.SUBTITLED}
 check(subtitled.audioLabel=="Legendado")
 val request = com.cinelume.iptv.ui.state.CineLumeViewModel.buildPlaybackRequest(item, subtitled)!!
 check(request.streamUrl == subtitled.streamUrl)
 check(request.fallbackStreamUrls.isEmpty())
 val remakes=CatalogGrouper.groupEntries("test",listOf(entry("O Filme (1999) HD",1),entry("O Filme (2025) FHD",2),entry("O Filme (2025) [4K]",3)))
 check(remakes.size==2)
 check(remakes.map{it.year}.toSet()==setOf(1999,2025))
 check(remakes.single{it.year==2025}.variants.size==2)
 check(!CatalogGrouper.detectIsDubbed("Filme (L)","Dublado"))
 check(!CatalogGrouper.detectIsDubbed("Sublime","Filmes"))
 check(CatalogGrouper.detectIsDubbed("Filme [D]","Legendado"))

}

}
