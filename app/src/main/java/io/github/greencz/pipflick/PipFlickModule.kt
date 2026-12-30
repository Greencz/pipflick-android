package io.github.greencz.pipflick

import io.github.greencz.pipflick.home.Shortcuts
import io.github.greencz.pipflick.home.StartedStore
import io.github.greencz.pipflick.links.LinkOpener
import io.github.greencz.pipflick.links.OpenRequests
import io.github.greencz.pipflick.notices.NoticePoster
import io.github.greencz.pipflick.notices.NoticeStore
import io.github.greencz.pipflick.notices.PushRegistration
import io.github.greencz.pipflick.notices.ServerCalls
import io.github.greencz.pipflick.offline.DownloadNews
import io.github.greencz.pipflick.offline.DownloadProgress
import io.github.greencz.pipflick.offline.NextEpisodes
import io.github.greencz.pipflick.offline.OfflinePlaces
import io.github.greencz.pipflick.offline.PlaceSync
import io.github.greencz.pipflick.offline.PlayDownload
import io.github.greencz.pipflick.offline.SeenDownloads
import io.github.greencz.pipflick.phone.AppLock
import io.github.greencz.pipflick.subtitles.SubtitleLookStore
import io.github.greencz.pipflick.update.AppUpdate
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** What PipFlick adds to the app it is built on. */
val pipFlickModule = module {
    single { OpenRequests() }
    single { LinkOpener(get(), get(), get(), get(), get(), get(), get()) }
    single { NoticeStore(androidContext()) }
    single { PushRegistration(androidContext(), get()) }
    single { NoticePoster(androidContext(), get()) }
    single { ServerCalls(get(), get(), get()) }
    single { AppUpdate(androidContext(), get(), get()) }
    single { AppLock(androidContext()) }
    single { StartedStore(androidContext(), get()) }
    single { Shortcuts(androidContext()) }
    single { OfflinePlaces(androidContext()) }
    single { PlaceSync(androidContext(), get(), get()) }
    single { DownloadProgress() }
    single { PlayDownload(get(), get()) }
    single { DownloadNews(get()) }
    single { SeenDownloads(get(), get()) }
    single { NextEpisodes(androidContext(), get(), get(), get(), get()) }
    single { SubtitleLookStore(androidContext()) }
}
