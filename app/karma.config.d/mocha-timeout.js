config.client = config.client || {};
config.client.mocha = Object.assign({}, config.client.mocha || {}, {
    timeout: 15000,
});
