//go:build !with_adblock

package libcore

import E "github.com/sagernet/sing/common/exceptions"

// Stubs used when the core is built without the Adblock extension
// (build tag `with_adblock`). The Kotlin side keeps the same API surface.

func AdblockStats(instance *BoxInstance) (results string) { return "" }

func AdblockStatsFromCache(databasePath string) (results string) { return "" }

func AdblockFilterMetadata(url string, databasePath string) (metadata string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockFilterMetadataForInstance(instance *BoxInstance, url string, databasePath string) (metadata string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockFilterMetadataMap(joinedUrls string, databasePath string) (results string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockFilterMetadataMapForInstance(instance *BoxInstance, joinedUrls string, databasePath string) (results string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockStoredFilterVersion(url string, databasePath string) (version string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockStoredFilterVersionForInstance(instance *BoxInstance, url string, databasePath string) (version string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockStoredFilterVersions(joinedUrls string, databasePath string) (results string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockStoredFilterVersionsForInstance(instance *BoxInstance, joinedUrls string, databasePath string) (results string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockPreCacheFilter(url string, databasePath string) (version string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockDeleteCachedFilter(url string, databasePath string) error {
	return E.New("adblock is not compiled in this build")
}

func AdblockDeleteCachedFilters(joinedUrls string, databasePath string) (err error) {
	return E.New("adblock is not compiled in this build")
}

func AdblockDeleteCachedFilterForInstance(instance *BoxInstance, url string, databasePath string) error {
	return E.New("adblock is not compiled in this build")
}

func AdblockDeleteCachedFiltersForInstance(instance *BoxInstance, joinedUrls string, databasePath string) (err error) {
	return E.New("adblock is not compiled in this build")
}

func AdblockReloadEngine(instance *BoxInstance) (err error) {
	return E.New("adblock is not compiled in this build")
}

func AdblockPreCacheFilterForInstance(instance *BoxInstance, url string, databasePath string) (version string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockPreCacheFilters(joinedUrls string, databasePath string) (results string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockPreCacheFiltersForInstance(instance *BoxInstance, joinedUrls string, databasePath string) (results string, err error) {
	return "", E.New("adblock is not compiled in this build")
}

func AdblockBundledResourcesPath() (string, error) {
	return "", E.New("adblock is not compiled in this build")
}

func EnsureAdblockCA(certificatePath string, keyPath string) error {
	return E.New("adblock is not compiled in this build")
}
