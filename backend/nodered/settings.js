// Configuracion de Node-RED para DTI Twin 3D
module.exports = {
    credentialSecret: process.env.NR_SECRET || "dti-twin-dev-secret",
    httpAdminRoot: '/',
    httpNodeRoot: '/api',
    uiHost: '0.0.0.0',
    uiPort: 1880,
    adminAuth: process.env.NR_ADMIN_PWD ? {
        type: "credentials",
        users: [{
            username: "admin",
            password: process.env.NR_ADMIN_PWD,
            permissions: "*"
        }],
        default: { permissions: "read" }
    } : undefined,
    flowFile: 'flows.json',
    flowFilePretty: true,
    envVar: true,
    apiMaxLength: '10mb',
    logging: {
        console: { level: "info", metrics: false, audit: false }
    },
    flowEncryption: true
};
