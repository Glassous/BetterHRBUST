/** Shared browser selection and local DNS guard for the offline browser fixtures. */
function browserTestLaunchOptions(resolverRules) {
  const executablePath = process.env.PLAYWRIGHT_EXECUTABLE_PATH;
  return {
    ...(executablePath ? { executablePath } : { channel: process.env.PLAYWRIGHT_CHANNEL || 'msedge' }),
    headless: true,
    args: ['--no-proxy-server', `--host-resolver-rules=${resolverRules},MAP * ~NOTFOUND`]
  };
}
module.exports = { browserTestLaunchOptions };
