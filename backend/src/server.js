const app = require('./app');
const config = require('./config/env');

app.listen(config.port, () => {
  console.log(`DisasterMesh API server listening on port ${config.port} (${config.nodeEnv})`);
});
