import globals from "globals";

const rules = {
    "no-undef": "error",
    "no-unused-vars": ["error", {args: "none", caughtErrors: "none"}],
};

export default [
    {
        files: ["src/mediaflow/static/js/*.js"],
        languageOptions: {globals: globals.browser},
        rules,
    },
    {
        files: ["src/mediaflow/static/js/navegador.js"],
        languageOptions: {sourceType: "script"},
    },
    {
        files: ["tests/frontend/*.mjs"],
        languageOptions: {globals: globals.node},
        rules,
    },
];
