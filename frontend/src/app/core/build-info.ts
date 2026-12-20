// BUILD_VERSION is set at build time (`ng build --define`, see scripts/build-version.mjs).
// `ng serve` does not define it, so development shows "dev".
declare const BUILD_VERSION: string | undefined;

/** Build version shown in the footer: <short commit>-DD-MM-YYYY. */
export const buildVersion: string = typeof BUILD_VERSION === 'string' ? BUILD_VERSION : 'dev';
