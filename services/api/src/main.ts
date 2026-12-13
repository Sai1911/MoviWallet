import 'reflect-metadata';
import { Controller, Get, Post, Body, Headers, Param, Module, Catch, ExceptionFilter, ArgumentsHost, HttpException } from '@nestjs/common';
import { NestFactory } from '@nestjs/core';
import { ZodError } from 'zod';
import helmet from 'helmet';
import {z} from 'zod';
import {report} from './report';
import {confirmCode,sendCode,transfer} from './features';
import {NestExpressApplication} from '@nestjs/platform-express';
import {existsSync} from 'node:fs';
import {resolve} from 'node:path';
import { WalletService,hashPassword } from './service';
import {chargeCard,linkCard,unlinkCard} from './advance';
@Controller('api/v1')
class ApiController {
 constructor(private readonly s:WalletService){}
 @Post('auth/code') code(@Body() b:unknown){return sendCode(this.s,b)}
 @Post('auth/confirm') confirm(@Body() b:unknown){return confirmCode(this.s,b,hashPassword)}
 @Post('transfers') async send(@Headers('authorization') h:string,@Headers('idempotency-key') k:string,@Body() b:unknown){return transfer(this.s,await this.s.actor(h,['USER']),k,b)}
 @Get('admin/photos/:id') async photos(@Headers('authorization') h:string,@Param('id') id:string){
 const a=await this.s.actor(h,['ADMIN']);z.string().uuid().parse(id);
 return this.s.transaction(async c=>{const files=(await c.query('SELECT kind,image FROM attachments WHERE application_id=$1',[id])).rows;
 await this.s.audit(c,a.id,'VIEW_EVIDENCE',id,'Consulta de documentos');
 return Object.fromEntries(files.map(f=>[f.kind,f.image.toString('base64')]))})
 }
 @Post('admin/pricing') async prices(@Headers('authorization') h:string,@Body() raw:unknown){
 const a=await this.s.actor(h,['ADMIN']);
 const amount=z.number().int().positive().max(10000).multipleOf(2);
 const b=z.object({a:amount,b:amount,start_hour:z.number().int().min(0).max(23),end_hour:z.number().int().min(1).max(24)}).strict().refine(x=>x.start_hour<x.end_hour).parse(raw);
 return this.s.transaction(async c=>{await c.query('UPDATE pricing SET a=$1,b=$2,start_hour=$3,end_hour=$4 WHERE id=1',[b.a,b.b,b.start_hour,b.end_hour]);await this.s.audit(c,a.id,'PRICING','1',JSON.stringify(b));return {ok:true}})
 }
 @Get('admin/report/:format') async exportFile(@Headers('authorization') h:string,@Param('format') format:string){
 await this.s.actor(h,['ADMIN']);z.enum(['pdf','xlsx']).parse(format);
 return report((await this.s.db.query('SELECT e.*,u.email FROM entries e JOIN users u ON u.id=e.user_id ORDER BY e.created_at DESC')).rows,format)
 }
 @Get('health') health(){return {ok:true,version:'0.5.0'}}
 @Post('auth/register') register(@Body() b:unknown){return this.s.register(b)}
 @Post('auth/login') login(@Body() b:unknown){return this.s.login(b)}
 @Post('auth/password') async password(@Headers('authorization') h:string,@Body() b:unknown){return this.s.changePassword(await this.s.actor(h,['USER']),h,b)}
 @Post('auth/logout') async logout(@Headers('authorization') h:string){await this.s.actor(h);return this.s.logout(h)}
 @Get('wallet') async wallet(@Headers('authorization') h:string){return this.s.wallet(await this.s.actor(h,['USER']))}
 @Post('applications') async apply(@Headers('authorization') h:string,@Body() b:unknown){return this.s.apply(await this.s.actor(h,['USER']),b)}
 @Post('topups') async topup(@Headers('authorization') h:string,@Headers('idempotency-key') k:string,@Body() b:unknown){return this.s.topup(await this.s.actor(h,['USER']),k,b)}
 @Post('credentials') async credential(@Headers('authorization') h:string,@Body() b:unknown){return this.s.credential(await this.s.actor(h,['USER']),b)}
 @Post('credentials/:id/revoke') async revoke(@Headers('authorization') h:string,@Param('id') id:string){return this.s.revoke(await this.s.actor(h,['USER','ADMIN']),id)}
 @Post('reader/challenges') async challenge(@Headers('authorization') h:string){return this.s.challenge(await this.s.actor(h,['READER']))}
 @Post('pay/challenge') async payChallenge(@Headers('authorization') h:string,@Body() b:unknown){return this.s.payChallenge(await this.s.actor(h,['USER']),b)}
 @Post('pay/offline') async offline(@Headers('authorization') h:string,@Body() b:unknown){return this.s.syncOffline(await this.s.actor(h,['USER']),b)}
 @Post('pay') async pay(@Headers('authorization') h:string,@Headers('idempotency-key') k:string,@Body() b:unknown){return this.s.pay(await this.s.actor(h,['USER']),k,b)}
 @Post('taps') async tap(@Headers('authorization') h:string,@Headers('idempotency-key') k:string,@Body() b:unknown){return this.s.tap(await this.s.actor(h,['READER']),k,b)}
 @Get('admin/registry') async registry(@Headers('authorization') h:string){await this.s.actor(h,['ADMIN']);const q=async(t:string)=>(await this.s.db.query('SELECT * FROM '+t+' ORDER BY dni')).rows;return {identidad:await q('padron_identidad'),estudiantes:await q('padron_estudiantes'),pnp:await q('padron_pnp'),conadis:await q('padron_conadis')}}
 @Post('admin/registry/:kind') async registryAdd(@Headers('authorization') h:string,@Param('kind') k:string,@Body() b:unknown){return this.s.registryAdd(await this.s.actor(h,['ADMIN']),k,b)}
 @Post('admin/registry/:kind/remove') async registryRemove(@Headers('authorization') h:string,@Param('kind') k:string,@Body() b:unknown){return this.s.registryRemove(await this.s.actor(h,['ADMIN']),k,b)}
 @Post('cards') async card(@Headers('authorization') h:string,@Body() b:unknown){const a=await this.s.actor(h,['USER']);return linkCard(this.s.db,a.id,b)}
 @Post('cards/remove') async removeCard(@Headers('authorization') h:string){const a=await this.s.actor(h,['USER']);return unlinkCard(this.s.db,a.id)}
 @Post('advance/pay') async payAdvance(@Headers('authorization') h:string){const a=await this.s.actor(h,['USER']);const r:any=await this.s.transaction(c=>chargeCard(c,a.id,(c,x,y,t,d)=>this.s.audit(c,x,y,t,d)));if(r.status==='DECLINED')throw new HttpException({message:'Tu tarjeta rechazó el cobro. Vincula otra tarjeta o recarga saldo.'},402);return r}
 @Get('admin') async admin(@Headers('authorization') h:string){await this.s.actor(h,['ADMIN']);return this.s.admin()}
 @Post('admin/applications/:id/review') async review(@Headers('authorization') h:string,@Param('id') id:string,@Body() b:unknown){return this.s.review(await this.s.actor(h,['ADMIN']),id,b)}
}
@Catch() class Errors implements ExceptionFilter {catch(e:unknown,host:ArgumentsHost){const r=host.switchToHttp().getResponse();if(e instanceof ZodError)return r.status(400).json({message:'Datos inválidos',fields:e.issues.map(i=>i.path.join('.'))});if(e instanceof HttpException)return r.status(e.getStatus()).json(e.getResponse());console.error('API error',e instanceof Error?e.message:'unknown');return r.status(500).json({message:'Error interno. No repitas una operación financiera con otra clave.'})}}
@Module({controllers:[ApiController],providers:[WalletService]})class AppModule{}
async function start(){const app=await NestFactory.create<NestExpressApplication>(AppModule,{bodyParser:false});app.useBodyParser('json',{limit:'3mb'});
 // En la nube (Render) hay un proxy delante: se confía en él para conocer la IP real en el límite de intentos.
 if(process.env.TRUST_PROXY==='true')app.set('trust proxy',1);
 // Panel de administración exportado como sitio estático y servido en la misma dirección que la API.
 const panel=process.env.ADMIN_STATIC_DIR?resolve(process.env.ADMIN_STATIC_DIR):'';
 if(panel&&existsSync(panel)){app.use(helmet({contentSecurityPolicy:{directives:{scriptSrc:["'self'","'unsafe-inline'"],imgSrc:["'self'",'data:','blob:']}}}));app.useStaticAssets(panel,{extensions:['html']});}
 else app.use(helmet());app.enableCors({origin:process.env.ADMIN_ORIGIN??'http://localhost:3000',allowedHeaders:['Content-Type','Authorization','Idempotency-Key'],methods:['GET','POST','OPTIONS']});
 const attempts=new Map<string,{count:number;until:number}>();app.use((req:any,res:any,next:any)=>{if(req.path.startsWith('/api/v1/auth/')){const now=Date.now();for(const[k,v]of attempts)if(v.until<now)attempts.delete(k);const key=req.ip+':'+req.path;const v=attempts.get(key)??{count:0,until:now+60000};v.count++;attempts.set(key,v);if(v.count>30)return res.status(429).json({message:'Demasiados intentos. Espera un minuto.'});}next()});
 app.useGlobalFilters(new Errors());app.enableShutdownHooks();await app.listen(Number(process.env.PORT??process.env.API_PORT??3001),process.env.API_HOST||'0.0.0.0');}
start().catch(e=>{console.error(e);process.exitCode=1});
