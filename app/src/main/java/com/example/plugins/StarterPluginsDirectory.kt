package com.example.plugins

import android.net.Uri

object StarterPluginsDirectory {

  /** Only YouTube ships installed. Other add-ons are added later by pasting a link or JSON. */
  fun allStarters(): List<PluginManifest> = bundledScriptAddons().filter { it.engineType == PluginEngineType.YOUTUBE }

  fun bundledScriptAddons(): List<PluginManifest> = listOf(createYouTubeManifest())

  fun createYouTubeManifest(): PluginManifest {
    return PluginManifest(
      id = "org.plexo.youtube",
      name = "YouTube (Ad-Free)",
      version = "1.0.0",
      author = "Cinora Open YouTube Engine",
      description = "Stream YouTube videos, Shorts, search, chapters, subtitles, comments, and auto-skip sponsors via SponsorBlock.",
      sourceUrl = "https://m.youtube.com",
      allowedDomains =
        listOf(
          "youtube.com",
          "www.youtube.com",
          "m.youtube.com",
          "youtu.be",
          "i.ytimg.com",
          "googlevideo.com",
          "accounts.google.com",
          "myaccount.google.com",
          "gstatic.com",
          "googleusercontent.com",
          "sponsor.ajay.app",
          "pipedapi.kavin.rocks",
          "pipedapi.tokhmi.xyz",
          "pipedapi.adminforge.de",
          "api.piped.private.coffee",
          "pipedapi.syncpundit.io",
          "inv.nadeko.net",
          "invidious.nerdvpn.de",
          "yewtu.be",
          "invidious.fdn.fr"
        ),
      urlPatterns =
        listOf(
          "youtube.com/watch",
          "youtube.com/shorts/",
          "m.youtube.com/watch",
          "youtu.be/"
        ),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.SHORTS,
          PluginCapability.COMMENTS,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.SUBTITLES,
          PluginCapability.SKIP_SEGMENTS,
          PluginCapability.ACCOUNT_LOGIN,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.YOUTUBE,
      categoryTag = "Trending & Video",
      endpoints =
        PluginEndpoints(
          homeFeedUrl = "https://pipedapi.kavin.rocks/trending?region=US",
          searchUrlTemplate = "https://pipedapi.kavin.rocks/search?q={query}&filter=all",
          loginUrl = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F"
        )
    )
  }

  fun createPeerTubeManifest(
    id: String,
    name: String,
    host: String,
    description: String,
    categoryTag: String = "Tech & Learning"
  ): PluginManifest {
    val cleanHost = host.lowercase().trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
    return PluginManifest(
      id = id,
      name = name,
      version = "1.0.0",
      author = "PeerTube Federation",
      description = description,
      sourceUrl = "https://$cleanHost",
      allowedDomains = listOf(cleanHost),
      urlPatterns = listOf("$cleanHost/w/", "$cleanHost/videos/watch/"),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.SHORTS,
          PluginCapability.COMMENTS,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.PEERTUBE,
      categoryTag = categoryTag,
      endpoints =
        PluginEndpoints(
          homeFeedUrl = "https://$cleanHost/api/v1/videos?count=20&sort=-trending",
          searchUrlTemplate = "https://$cleanHost/api/v1/search/videos?search={query}&count=20",
          loginUrl = "https://$cleanHost/login"
        )
    )
  }

  fun createNasaManifest(): PluginManifest {
    return PluginManifest(
      id = "org.plexo.public.nasa",
      name = "NASA 4K Space Videos",
      version = "1.0.0",
      author = "NASA Public Media Archive",
      description = "Official public-domain NASA space exploration, Earth observation, and rocket launch videos.",
      sourceUrl = "https://images-api.nasa.gov",
      allowedDomains = listOf("images-api.nasa.gov", "images-assets.nasa.gov"),
      urlPatterns = listOf("images.nasa.gov/details/"),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.NASA_PUBLIC,
      categoryTag = "Science & Space",
      endpoints =
        PluginEndpoints(
          homeFeedUrl = "https://images-api.nasa.gov/search?q=james+webb+earth&media_type=video",
          searchUrlTemplate = "https://images-api.nasa.gov/search?q={query}&media_type=video"
        )
    )
  }

  fun createArchiveOrgManifest(
    id: String,
    name: String,
    collection: String,
    description: String,
    categoryTag: String = "Movies & Shorts"
  ): PluginManifest {
    val homeQuery = Uri.encode("collection:$collection AND mediatype:movies")
    val searchQuery = Uri.encode("mediatype:movies AND ({query})")
    return PluginManifest(
      id = id,
      name = name,
      version = "1.0.0",
      author = "Internet Archive",
      description = description,
      sourceUrl = "https://archive.org/details/$collection",
      allowedDomains = listOf("archive.org"),
      urlPatterns = listOf("archive.org/details/"),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.ARCHIVE_ORG,
      categoryTag = categoryTag,
      endpoints =
        PluginEndpoints(
          homeFeedUrl =
            "https://archive.org/advancedsearch.php?q=$homeQuery&fl[]=identifier,title,creator&sort[]=downloads+desc&rows=18&output=json",
          searchUrlTemplate =
            "https://archive.org/advancedsearch.php?q=$searchQuery&fl[]=identifier,title,creator&sort[]=downloads+desc&rows=18&output=json"
        )
    )
  }

  fun createWikimediaManifest(): PluginManifest {
    return PluginManifest(
      id = "org.plexo.public.wikimedia",
      name = "Wikimedia Open Videos",
      version = "1.0.0",
      author = "Wikimedia Commons",
      description = "Public-domain science, nature, and documentary clips from Wikimedia Commons.",
      sourceUrl = "https://commons.wikimedia.org",
      allowedDomains = listOf("commons.wikimedia.org", "upload.wikimedia.org"),
      urlPatterns = listOf("commons.wikimedia.org/wiki/File:"),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.WIKIMEDIA_COMMONS,
      categoryTag = "Docs & Culture",
      endpoints =
        PluginEndpoints(
          homeFeedUrl =
            "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=filetype:video+nature+time+lapse&gsrlimit=15&prop=imageinfo&iiprop=url|mime&format=json",
          searchUrlTemplate =
            "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=filetype:video+{query}&gsrlimit=15&prop=imageinfo&iiprop=url|mime&format=json"
        )
    )
  }

  fun createRssVideoManifest(
    id: String,
    name: String,
    feedUrl: String,
    allowedDomains: List<String>
  ): PluginManifest {
    return PluginManifest(
      id = id,
      name = name,
      version = "1.0.0",
      author = "RSS Media Feed",
      description = "Video feed parsed from $feedUrl",
      sourceUrl = feedUrl,
      allowedDomains = allowedDomains.distinct(),
      capabilities =
        listOf(
          PluginCapability.HOME_FEED,
          PluginCapability.SEARCH,
          PluginCapability.RELATED_VIDEOS,
          PluginCapability.DOWNLOADS
        ),
      engineType = PluginEngineType.RSS_MEDIA,
      categoryTag = "Custom Feeds",
      endpoints = PluginEndpoints(homeFeedUrl = feedUrl)
    )
  }
}
