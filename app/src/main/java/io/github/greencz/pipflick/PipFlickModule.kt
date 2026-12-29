package io.github.greencz.pipflick

import io.github.greencz.pipflick.links.LinkOpener
import io.github.greencz.pipflick.links.OpenRequests
import io.github.greencz.pipflick.notices.NoticePoster
import io.github.greencz.pipflick.notices.NoticeStore
import io.github.greencz.pipflick.notices.PushRegistration
import io.github.greencz.pipflick.notices.ServerCalls
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** What PipFlick adds to the app it is built on. */
val pipFlickModule = module {
    single { OpenRequests() }
    single { LinkOpener(get(), get(), get(), get(), get(), get()) }
    single { NoticeStore(androidContext()) }
    single { PushRegistration(androidContext(), get()) }
    single { NoticePoster(androidContext(), get()) }
    single { ServerCalls(get(), get(), get()) }
}
