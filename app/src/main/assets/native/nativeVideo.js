/*
 * On a TV the app plays the film itself, behind the page (TvVideo.kt). The page works with a video element, so this gives one
 * another inside: it has a time, it plays, pauses and tells about it like any other, only its picture is somewhere else.
 */
(() => {
    const channel = window.PipFlickVideo;
    if (!channel) return;

    const HAVE_NOTHING = 0;
    const HAVE_METADATA = 1;
    const HAVE_CURRENT_DATA = 2;
    const HAVE_ENOUGH_DATA = 4;
    const TIME_UPDATE = 250;
    /** Moved only once, when the page has stopped moving it. */
    const SETTLED = 120;

    let films = 0;
    let wishes = 0;
    /** The one that plays. There is only one picture. */
    let current;

    const want = (what, details) => {
        wishes += 1;
        channel.postMessage(JSON.stringify({ want: what, wish: wishes, ...details }));
        return wishes;
    };

    channel.onmessage = ({ data }) => {
        const state = JSON.parse(data);
        if (current && current.film === state.film) current.onState(state);
    };

    const toRanges = (end) => ({ length: end > 0 ? 1 : 0, start: () => 0, end: () => end });

    class Film {
        constructor(video) {
            this.video = video;
            this.film = 0;
            this.volume = 1;
            this.isMuted = false;
            this.rate = 1;
            this.fit = 'auto';
            this.firstSound = -1;
            this.reset();
        }

        reset() {
            this.src = '';
            this.state = null;
            this.heardAt = 0;
            this.isPaused = true;
            this.readyState = HAVE_NOTHING;
            this.error = null;
            this.hasEnded = false;
            this.isRunning = false;
            this.isWaiting = false;
            /** Where it jumps to, until it is there. */
            this.target = null;
            this.pausedBy = 0;
            this.promises = [];
            clearInterval(this.timer);
        }

        fire(name) {
            this.video.dispatchEvent(new Event(name));
        }

        load(src) {
            const old = this.src;
            this.settle(new DOMException('Something else was opened', 'AbortError'));
            this.reset();
            if (!src) {
                if (old && current === this) {
                    want('stop');
                    current = undefined;
                }
                return;
            }
            const [ url, place ] = src.split('#t=');
            this.src = src;
            current = this;
            films += 1;
            this.film = films;
            this.target = parseFloat(place) || null;
            want('fit', { fit: this.fit });
            want('load', { film: this.film, url: new URL(url, document.baseURI).href, start: Math.round((this.target || 0) * 1000), sound: this.firstSound });
            want('volume', { volume: this.isMuted ? 0 : this.volume });
            want('rate', { rate: this.rate });
            this.fire('loadstart');
        }

        get time() {
            if (this.target !== null) return this.target;
            if (!this.state) return 0;
            const passed = this.isRunning ? (performance.now() - this.heardAt) * this.state.rate : 0;
            const time = (this.state.position + passed) / 1000;
            return this.duration > 0 ? Math.min(time, this.duration) : time;
        }

        set time(seconds) {
            if (!this.src) return;
            this.target = Math.max(0, seconds);
            this.hasEnded = false;
            this.seekWish = want('seek', { position: Math.round(this.target * 1000) });
            this.fire('seeking');
            this.fire('timeupdate');
        }

        get duration() {
            return this.state && this.state.duration ? this.state.duration / 1000 : NaN;
        }

        play() {
            if (!this.src) return Promise.reject(new DOMException('There is no film', 'NotSupportedError'));
            if (this.error) return Promise.reject(new DOMException(this.error.message, 'NotSupportedError'));
            if (this.hasEnded) this.time = 0;
            if (this.isPaused) {
                this.isPaused = false;
                this.pausedBy = want('on', { isOn: true });
                this.fire('play');
            }
            if (this.isRunning) return Promise.resolve();
            return new Promise((resolve, reject) => this.promises.push({ resolve, reject }));
        }

        pause() {
            if (this.isPaused) return;
            this.isPaused = true;
            this.pausedBy = want('on', { isOn: false });
            this.settle(new DOMException('It was paused', 'AbortError'));
            this.fire('timeupdate');
            this.fire('pause');
        }

        /** The chat takes a part of the screen, and the picture is where the page keeps its place. */
        watchPlace() {
            let last = '';
            let timer;
            const tell = () => {
                if (current !== this) return;
                const { left, top, width, height } = this.video.getBoundingClientRect();
                if (!width || !height) return;
                const place = {
                    left: left / window.innerWidth,
                    top: top / window.innerHeight,
                    width: width / window.innerWidth,
                    height: height / window.innerHeight
                };
                if (JSON.stringify(place) === last) return;
                last = JSON.stringify(place);
                want('place', place);
            };
            new ResizeObserver(() => {
                clearTimeout(timer);
                timer = setTimeout(tell, SETTLED);
            }).observe(this.video);
        }

        /** Whoever waits for the film to run. */
        settle(error) {
            const waiting = this.promises;
            this.promises = [];
            for (const { resolve, reject } of waiting) {
                if (error) reject(error);
                else resolve();
            }
        }

        onState(state) {
            const old = this.state;
            this.state = state;
            this.heardAt = performance.now();
            if (this.error) return;
            if (state.error) {
                this.fail(state.error);
                return;
            }

            const hasPicture = state.width > 0 || state.isReady;
            if (this.readyState < HAVE_METADATA && state.duration && hasPicture) {
                this.readyState = HAVE_METADATA;
                this.fire('durationchange');
                this.fire('loadedmetadata');
            } else if (old && old.duration !== state.duration && this.readyState >= HAVE_METADATA) {
                this.fire('durationchange');
            }
            if (old && (old.width !== state.width || old.height !== state.height)) this.fire('resize');

            const wasReady = this.readyState;
            if (state.isReady && (state.duration || state.width)) this.readyState = HAVE_ENOUGH_DATA;
            else if (this.readyState > HAVE_CURRENT_DATA && !state.hasEnded) this.readyState = HAVE_CURRENT_DATA;
            if (this.readyState === HAVE_ENOUGH_DATA && wasReady <= HAVE_METADATA) this.fire('loadeddata');
            if (this.readyState === HAVE_ENOUGH_DATA && wasReady < HAVE_ENOUGH_DATA) this.fire('canplay');

            // The app is still at the old place until it did what was asked of it
            const isThere = this.target !== null && state.wish >= (this.seekWish || 0) && state.isReady;
            if (isThere) {
                const wasAsked = !!this.seekWish;
                this.target = null;
                this.seekWish = 0;
                if (wasAsked) this.fire('seeked');
                this.fire('timeupdate');
            }

            // Another app may take the sound away, and then nobody pressed pause here
            if (state.wish >= this.pausedBy && state.isOn === this.isPaused && !state.hasEnded) {
                this.isPaused = !state.isOn;
                this.fire(this.isPaused ? 'pause' : 'play');
            }
            this.follow(state);
            if (!old || old.buffered !== state.buffered) this.fire('progress');
        }

        follow(state) {
            const isRunning = state.isRunning && !this.isPaused;
            if (isRunning && !this.isRunning) {
                this.isRunning = true;
                this.isWaiting = false;
                this.video.removeAttribute('poster');
                this.settle();
                this.fire('playing');
                clearInterval(this.timer);
                this.timer = setInterval(() => this.fire('timeupdate'), TIME_UPDATE);
            } else if (!isRunning && this.isRunning) {
                this.isRunning = false;
                clearInterval(this.timer);
            }
            if (!isRunning && !this.isPaused && !state.isReady && !state.hasEnded && !this.isWaiting) {
                this.isWaiting = true;
                this.fire('waiting');
            }
            if (state.hasEnded && !this.hasEnded && this.target === null) {
                this.hasEnded = true;
                this.isPaused = true;
                this.fire('timeupdate');
                this.fire('pause');
                this.fire('ended');
            }
        }

        fail(code) {
            this.error = { code, message: 'The app could not play it' };
            this.isRunning = false;
            clearInterval(this.timer);
            this.settle(new DOMException(this.error.message, 'NotSupportedError'));
            this.fire('error');
        }

        get sounds() {
            const film = this;
            return (this.state ? this.state.sounds : []).map(({ language, label, isOn }, index) => ({
                language,
                label,
                get enabled() {
                    return isOn;
                },
                set enabled(value) {
                    if (value) want('sound', { index });
                }
            }));
        }
    }

    const dress = (video) => {
        const film = new Film(video);
        const getters = {
            src: () => film.src,
            currentSrc: () => film.src,
            duration: () => film.duration,
            paused: () => film.isPaused,
            ended: () => film.hasEnded,
            error: () => film.error,
            seeking: () => !!film.seekWish,
            readyState: () => film.readyState,
            currentTime: () => film.time,
            videoWidth: () => (film.state ? film.state.width : 0),
            videoHeight: () => (film.state ? film.state.height : 0),
            buffered: () => toRanges(film.state ? film.state.buffered / 1000 : 0),
            seekable: () => toRanges(film.duration || 0),
            volume: () => film.volume,
            muted: () => film.isMuted,
            playbackRate: () => film.rate,
            audioTracks: () => film.sounds
        };
        const setters = {
            src: (value) => film.load(value),
            currentTime: (value) => {
                film.time = value;
            },
            volume: (value) => {
                film.volume = value;
                want('volume', { volume: film.isMuted ? 0 : value });
                film.fire('volumechange');
            },
            muted: (value) => {
                film.isMuted = value;
                want('volume', { volume: value ? 0 : film.volume });
                film.fire('volumechange');
            },
            playbackRate: (value) => {
                if (value === film.rate) return;
                film.rate = value;
                want('rate', { rate: value });
                film.fire('ratechange');
            }
        };
        for (const [ name, get ] of Object.entries(getters)) {
            Object.defineProperty(video, name, { configurable: true, get, set: setters[name] || (() => {}) });
        }
        film.watchPlace();
        Object.assign(video, {
            play: () => film.play(),
            pause: () => film.pause(),
            load: () => {},
            canPlayType: () => 'probably',
            setFirstSound: (index) => {
                film.firstSound = index;
            },
            setFit: (fit) => {
                film.fit = fit;
                want('fit', { fit });
            },
            getVideoPlaybackQuality: () => ({
                droppedVideoFrames: film.state ? film.state.lost : 0,
                corruptedVideoFrames: 0,
                totalVideoFrames: 0,
                creationTime: performance.now()
            }),
            requestVideoFrameCallback: (callback) => requestAnimationFrame((now) => callback(now, {
                mediaTime: film.time,
                expectedDisplayTime: now,
                presentationTime: now,
                presentedFrames: 0,
                width: video.videoWidth,
                height: video.videoHeight
            })),
            cancelVideoFrameCallback: (id) => cancelAnimationFrame(id)
        });
        return true;
    };

    window.PipFlickVideoElement = { dress };
})();
