/** STATIC_EXPORT=true genera el panel como sitio estático (carpeta out) para servirlo desde la API en la nube. */
export default process.env.STATIC_EXPORT==='true'?{output:'export',images:{unoptimized:true}}:{};
