const fs=require('node:fs');
function run(html,root){
 const assert=(v,m)=>{if(!v)throw new Error(m)};
 assert(html===root,'HTML copies differ');
 const js=html.split('<script>')[1].split('</script>')[0];new Function(js);
 const ids=new Set([...html.matchAll(/\bid="([^"]+)"/g)].map(x=>x[1]));
 for(const m of js.matchAll(/\$\('([^']+)'\)/g))assert(ids.has(m[1]),'Missing UI element '+m[1]);
 const section=(a,b)=>{const i=js.indexOf(a),j=js.indexOf(b,i+1);assert(i>=0&&j>i,'Missing '+a);return js.slice(i,j)};
 const funcs=section('function buildBalanceIndex(','function balancesIndex(')+section('function periodBalances(','function customerPeriod(')+section('function effectiveDocs(','function unifiedLedger(')+section('function customerGrossTotals(','function currentGross(')+section('function afnValue(','function valuationText(')+section('function valuationTotals(','function financeTile(')+section('function computeProfit(','let profitCacheDB=')+section('function amount(','function parseRate(')+section('function morningRateDefaults(','function refreshMorningRates(')+section('function voiceNormalize(','let voiceDraft=');
 function cases(){
 const cs=['AFN','USD','IRTC','IRTB'],customers=[{id:'a',name:'احمد'},{id:'b',name:'خلیل احمد'}],currencies=cs.map(code=>({code,active:true,name:code==='AFN'?'افغانی':code==='USD'?'دالر':code==='IRTC'?'تومان نقدی':'تومان بانکی'}));
 const p=(cur,delta,customer='a')=>({account:'customer',cur,delta,customer}),cash=(cur,delta)=>({account:'cash',cur,delta}),t=(id,date,kind,lines,extra={})=>({id,date,kind,lines,...extra}),day='2027-01-02',prior='2027-01-01',m=100;
 const a=t('a',day,'customerOpening',[p('AFN',866100*m)]),wrong=t('b',day,'convert',[p('AFN',855000*m),p('IRTC',-3000000000*m)]),rev=t('rb',day,'reverse',wrong.lines.map(x=>({...x,delta:-x.delta})),{reverses:'b'}),buy=t('c',day,'convert',[p('IRTC',3000000000*m),p('AFN',-855000*m)]),bank=t('d',day,'convert',[p('IRTB',600000000*m),p('AFN',-138000*m)]);
 const docs=[a,wrong,rev,buy,bank],d=cleanCustomerLedger(docs,'a',cs,day,day),ix=buildBalanceIndex({tx:docs,customers,currencies});
 assert(d.entries.length===5&&d.summary.length===3,'Cancelled rows or unused currency shown');for(const r of d.summary)assert(r.end===ix.clients.get('a')[r.cur],'Ledger balance mismatch');
 assert(d.summary.find(x=>x.cur==='AFN').end===-126900*m,'AFN balance');
 const first=t('e',prior,'deposit',[cash('AFN',500*m),p('AFN',500*m)]),cancel=t('f',day,'reverse',first.lines.map(x=>({...x,delta:-x.delta})),{reverses:'e'});
 assert(cleanCustomerLedger([first,cancel],'a',cs,prior,prior).summary[0].end===500*m,'Historical statement');assert(cleanCustomerLedger([first,cancel],'a',cs,day,day).summary.length===0,'Cross-period cancellation');
 const gross=customerGrossTotals([{id:'a',name:'a',balance:{AFN:-100*m}},{id:'b',name:'b',balance:{AFN:100*m}}],cs);
 assert(gross.AFN.receivable===100*m&&gross.AFN.payable===100*m,'Gross balances netted');
 const v=valuationTotals({AFN:1000*m},[{id:'a',balance:{AFN:-100*m,IRTC:1000000*m}}],{},{});assert(v.negative===100*m&&v.positive===null&&v.equity===null,'Missing exchange rate');
 const purchase=t('g',day,'convert',[p('IRTC',-1000000*m),p('AFN',230*m)]),sale=t('h',day,'convert',[p('IRTC',1000000*m),p('AFN',-240*m)]);
 const fee=t('i',day,'fee',[cash('AFN',5*m)]),expense=t('j',day,'expense',[cash('AFN',-2*m)]);
 const r=computeProfit([purchase,sale,fee,expense],day).result;assert(r.fx===10*m&&r.fee===5*m&&r.expense===2*m&&r.fxNative.IRTC.afn===10*m,'Realized FX profit');
 const x=computeProfit([purchase,sale,t('k',day,'reverse',sale.lines.map(x=>({...x,delta:-x.delta})),{reverses:'h'})],day).result;assert(x.fx===0,'Reversed profit');
 assert(computeProfit([purchase],day).result.fx===0,'Unrealized profit');
 const voice=parseVoiceCommand('۲۰ هزار افغانی رسید احمد بگیر',customers,currencies);assert(voice.n===20000*m&&voice.customer==='a'&&voice.kind==='deposit','Voice amount');
 assert(parseVoiceCommand('رسید خلیل احمد پنج هزار دالر',customers,currencies).customer==='b','Voice name');
 for(const cmd of ['رسید احمد ۲۰ تومان','رسید برد احمد ۲۰ افغانی','رسید احمد صفر هزار افغانی']){let failed=false;try{parseVoiceCommand(cmd,customers,currencies)}catch(e){failed=true}assert(failed,'Ambiguous command accepted')}
 const rates={USD:{rate:67,date:day},USDT:{rate:68,date:day},IRTC:{rate:.00023,date:day},EUR:{rate:70,date:prior}};
 assert(morningRateDefaults(rates,'USD','AFN','multiply',day).conversion==='67','Morning USD default');
 assert(morningRateDefaults(rates,'AFN','USD','divide',day).conversion==='67','Inverse rate');
 assert(Math.abs(1000000/Number(morningRateDefaults(rates,'IRTC','AFN','divide',day).conversion)-230)<.000001,'Toman unit');
 assert(Math.abs(Number(morningRateDefaults(rates,'USD','USDT','multiply',day).conversion)-67/68)<1e-10,'Cross rate');
 assert(morningRateDefaults(rates,'EUR','AFN','multiply',day).conversion==='','Old rate not applied');
 return 'Accounting regression tests passed';
 }
 return new Function('assert','const localDay=x=>x.slice(0,10),afKey=localDay,shortKind=x=>x;'+funcs+'\nreturn ('+cases.toString()+')();')(assert);
}
console.log(run(fs.readFileSync('app/src/main/assets/index.html','utf8'),fs.readFileSync('index.html','utf8')));
