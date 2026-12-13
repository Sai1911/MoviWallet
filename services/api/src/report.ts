import {zipSync,strToU8} from 'fflate';
import PDFDocument from 'pdfkit';
import {StreamableFile} from '@nestjs/common';
export async function report(rows:any[],format:string){
 const columns=['Fecha (Lima)','Cuenta','Movimiento','Servicio','Importe (S/)','Saldo (S/)','Comprobante'];
 const values=rows.map(r=>[r.created_at.toLocaleString('es-PE',{timeZone:'America/Lima'}),r.email,({TOPUP:'Recarga',TRIP:'Viaje',SENT:'Envío',RECEIVED:'Recepción',REPAY:'Pago de pasaje de emergencia'} as Record<string,string>)[r.type],(({A:'Corredor',B:'Tren'} as Record<string,string>)[r.operator_id]??'—'),r.amount/100,r.balance_after/100,r.id]);
 const disposition='attachment; filename="MoviWallet.'+format+'"';
 if(format==='xlsx'){
 const ns='http://schemas.openxmlformats.org/spreadsheetml/2006/main';
 const rel='http://schemas.openxmlformats.org/officeDocument/2006/relationships';
 const links=(type:string,target:string)=>strToU8('<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="'+rel+'/'+type+'" Target="'+target+'"/></Relationships>');
 const xml=(s:string)=>s.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F]/g,'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
 const body=[columns,...values].map((row,i)=>'<row r="'+(i+1)+'">'+row.map((v,j)=>{
 const ref=String.fromCharCode(65+j)+(i+1);
 return typeof v==='number'?'<c r="'+ref+'"><v>'+v+'</v></c>':'<c r="'+ref+'" t="inlineStr"><is><t>'+xml(v)+'</t></is></c>'
 }).join('')+'</row>').join('');
 const widths=[30,48,18,12,18,18,44].map((w,i)=>'<col min="'+(i+1)+'" max="'+(i+1)+'" width="'+w+'" customWidth="1"/>').join('');
 const bytes=zipSync({
 '[Content_Types].xml':strToU8('<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>'),
 '_rels/.rels':links('officeDocument','xl/workbook.xml'),
 'xl/workbook.xml':strToU8('<workbook xmlns="'+ns+'" xmlns:r="'+rel+'"><sheets><sheet name="Movimientos" sheetId="1" r:id="rId1"/></sheets></workbook>'),
 'xl/_rels/workbook.xml.rels':links('worksheet','worksheets/sheet1.xml'),
 'xl/worksheets/sheet1.xml':strToU8('<worksheet xmlns="'+ns+'"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" state="frozen"/></sheetView></sheetViews><cols>'+widths+'</cols><sheetData>'+body+'</sheetData><autoFilter ref="A1:G'+(values.length+1)+'"/></worksheet>')
 });
 return new StreamableFile(Buffer.from(bytes),{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',disposition});
 }
 const pdf=new PDFDocument({size:'A4',layout:'landscape',margin:32});
 const chunks:Buffer[]=[];const done=new Promise<Buffer>((resolve,reject)=>{pdf.on('data',x=>chunks.push(x));pdf.on('end',()=>resolve(Buffer.concat(chunks)));pdf.on('error',reject)});
 const x=[32,143,338,407,455,525,590];
 function heading(){
 pdf.font('Helvetica-Bold').fontSize(17).fillColor('#103940').text('MoviWallet   /   Movimientos de cuentas',32,28);
 pdf.fontSize(9).text('Saldo académico en soles. Cada transferencia genera un envío y una recepción.',32,54);
 pdf.rect(32,74,778,22).fill('#006e79');pdf.fillColor('white').fontSize(8);
 columns.forEach((v,i)=>pdf.text(v,x[i]+3,81,{lineBreak:false}));pdf.font('Helvetica').fillColor('#103940');
 }
 heading();let y=104;
 for(const r of values){
 const height=Math.max(23,pdf.heightOfString(String(r[1]),{width:185})+10);
 if(y+height>550){pdf.addPage();heading();y=104}
 r.forEach((v,i)=>pdf.text(typeof v==='number'?v.toFixed(2):v,x[i]+3,y,{width:(x[i+1]??810)-x[i]-7}));
 y+=height;pdf.moveTo(32,y-5).lineTo(810,y-5).strokeColor('#d6e6e4').stroke();
 }
 if(!values.length)pdf.text('Aún no hay movimientos.',35,105);
 pdf.end();return new StreamableFile(await done,{type:'application/pdf',disposition});
}
