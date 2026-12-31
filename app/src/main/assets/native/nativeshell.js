const isTv = window.NativeInterface.isTv();

/** Everything about files, other apps and casting is for phones. */
const TV_FEATURES = [
    "displaylanguage",
    "exit",
    "htmlaudioautoplay",
    "htmlvideoautoplay",
    "multiserver",
    "physicalvolumecontrol",
    "remotecontrol",
    "subtitleappearancesettings",
    "subtitleburnsettings"
];

const features = isTv ? TV_FEATURES : [
    "castmenuhashchange",
    "clientsettings",
    "displaylanguage",
    "downloadmanagement",
    "exit",
    "externallinks",
    "filedownload",
    "fileinput",
    "htmlaudioautoplay",
    "htmlvideoautoplay",
    "multiserver",
    "physicalvolumecontrol",
    "remotecontrol",
    "subtitleappearancesettings",
    "subtitleburnsettings"
];

const plugins = isTv ? ['NavigationPlugin'] : [
    'NavigationPlugin',
    'ExoPlayerPlugin',
    'ExternalPlayerPlugin',
    'MediaSegmentsPlugin'
];

// Add plugin loaders
for (const plugin of plugins) {
    window[plugin] = async () => {
        const pluginDefinition = await import(`/native/${plugin}.js`);
        return pluginDefinition[plugin];
    };
}

const { deviceId, deviceName, appName, appVersion } = JSON.parse(window.NativeInterface.getDeviceInformation());
const codecCaps = JSON.parse(window.NativeInterface.getCodecCapabilities());

window.NativeShell = {
    enableFullscreen() {
        window.NativeInterface.enableFullscreen();
    },

    disableFullscreen() {
        window.NativeInterface.disableFullscreen();
    },

    openUrl(url, target) {
        window.NativeInterface.openUrl(url);
    },

    updateMediaSession(mediaInfo) {
        window.NativeInterface.updateMediaSession(JSON.stringify(mediaInfo));
    },

    hideMediaSession() {
        window.NativeInterface.hideMediaSession();
    },

    updateVolumeLevel(value) {
        window.NativeInterface.updateVolumeLevel(value);
    },

    downloadFile(downloadInfo) {
        window.NativeInterface.downloadFiles(JSON.stringify([downloadInfo]));
    },

    downloadFiles(downloadInfo) {
        window.NativeInterface.downloadFiles(JSON.stringify(downloadInfo));
    },

    openDownloadManager() {
        window.NativeInterface.openDownloadManager();
    },

    openClientSettings() {
        window.NativeInterface.openClientSettings();
    },

    selectServer() {
        window.NativeInterface.openServerSelection();
    },

    getPlugins() {
        return plugins;
    },

    async execCast(action, args, callback) {
        this.castCallbacks = this.castCallbacks || {};
        this.castCallbacks[action] = callback;
        window.NativeInterface.execCast(action, JSON.stringify(args));
    },

    async castCallback(action, keep, err, result) {
        const callbacks = this.castCallbacks || {};
        const callback = callbacks[action];
        callback && callback(err || null, result);
        if (!keep) {
            delete callbacks[action];
        }
    }
};

if (isTv) {
    // The TV look is made for a screen this wide. Android would give the page less, and everything would be too big
    document.querySelector('meta[name=viewport]').content = 'width=1280';

    Object.assign(window.NativeShell, {
        // The app plays the film behind the page
        attachVideo: (video) => window.PipFlickVideoElement?.dress(video) === true,
        hideKeyboard: () => window.NativeInterface.hideKeyboard(),
        // Android would show it among the notifications, which a TV has none of
        updateMediaSession() {},
        hideMediaSession() {},
        // The page fills the screen anyway
        enableFullscreen() {},
        disableFullscreen() {}
    });
}

/** The films that the app plays and the music and subtitles that the page does. */
function getTvProfile(profile) {
    const films = JSON.parse(window.NativeInterface.getTvProfile());
    const isForMusic = ({ Type }) => Type === 'Audio';
    return {
        ...profile,
        MaxStaticBitrate: films.MaxStaticBitrate,
        DirectPlayProfiles: [ ...films.DirectPlayProfiles, ...profile.DirectPlayProfiles.filter(isForMusic) ],
        TranscodingProfiles: [ ...films.TranscodingProfiles, ...profile.TranscodingProfiles.filter(isForMusic) ],
        ContainerProfiles: [],
        CodecProfiles: [ ...films.CodecProfiles, ...profile.CodecProfiles.filter(isForMusic) ]
    };
}

function getDeviceProfile(profileBuilder, item) {
    const profile = profileBuilder();
    return isTv && window.PipFlickVideoElement ? getTvProfile(profile) : profile;
}

window.NativeShell.AppHost = {
    init() {},
    getDefaultLayout() {
        return isTv ? "tv" : "mobile";
    },
    supports(command) {
        command = command.toLowerCase();
        if (command === "chromecast") {
            return !isTv && window.NativeInterface.hasChromecast();
        }
        return features.includes(command);
    },
    getDeviceProfile,
    deviceName() {
        return deviceName;
    },
    deviceId() {
        return deviceId;
    },
    appName() {
        return appName;
    },
    appVersion() {
        return appVersion;
    },
    exit() {
        window.NativeInterface.exitApp();
    }
};
