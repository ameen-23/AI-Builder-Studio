package com.ameen.aibuilderstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ameen.aibuilderstudio.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class ApiEntry(val id:String,val name:String,val endpoint:String,val model:String,val preset:Boolean=false)
private val presets=listOf(
 ApiEntry("openrouter","OpenRouter","https://openrouter.ai/api/v1","openrouter/free",true),
 ApiEntry("cloudflare","Cloudflare Workers AI","https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT_ID/ai/v1","@cf/meta/llama-3.1-8b-instruct",true),
 ApiEntry("gemini","Google Gemini","https://generativelanguage.googleapis.com/v1beta","gemini-2.5-flash",true),
 ApiEntry("sandbase","SandBase AI","","",true)
)
@Composable fun ApiManagerScreen(vm:StudioViewModel,back:()->Unit){
 var entries by remember{mutableStateOf(presets)}
 var keys by remember{mutableStateOf<Map<String,String>>(emptyMap())}
 var auto by remember{mutableStateOf(true)}
 var loaded by remember{mutableStateOf(false)}
 var name by remember{mutableStateOf("")}; var endpoint by remember{mutableStateOf("")}
 var model by remember{mutableStateOf("")}; var key by remember{mutableStateOf("")}
 LaunchedEffect(Unit){
  val stored=runCatching{JSONArray(vm.setting("api_provider_entries","[]")).let{a->(0 until a.length()).map{i->a.getJSONObject(i).let{o->val id=o.getString("id");ApiEntry(id,o.getString("name"),o.optString("endpoint"),o.optString("model"),presets.any{p->p.id==id})}}}}.getOrDefault(emptyList())
  val custom=runCatching{JSONArray(vm.setting("custom_api_entries","[]")).let{a->(0 until a.length()).map{i->a.getJSONObject(i).let{o->ApiEntry(o.getString("id"),o.getString("name"),o.optString("endpoint"),o.optString("model"))}}}}.getOrDefault(emptyList())
  entries=if(stored.isNotEmpty())stored else presets+custom
  auto=vm.setting("api_auto_select","true")=="true"
  val saved=mutableMapOf<String,String>(); withContext(Dispatchers.IO){entries.forEach{saved[it.id]=vm.secrets.get("api_key_${it.id}")}}
  keys=saved; loaded=true
 }
 Page("✧ API Manager",back){
  Text("Manage AI providers. API keys are encrypted on this device.",color=Color(0xFFBFC5D6))
  Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF171D2B)),border=BorderStroke(1.dp,Color(0xFFE9D49B))){
   Row(Modifier.fillMaxWidth().padding(14.dp),horizontalArrangement=Arrangement.SpaceBetween){
    Column(Modifier.weight(1f)){Text("Automatic provider selection",fontWeight=FontWeight.Bold);Text("Try saved providers in order and switch automatically if one fails.",style=MaterialTheme.typography.bodySmall)}
    Switch(auto,{auto=it})
   }
  }
  entries.forEach{e->
   var open by remember(e.id){mutableStateOf(false)}
   Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,if(e.preset)Color(0xFF58E7E8)else Color(0xFFB28CFF)),colors=CardDefaults.cardColors(containerColor=Color(0xFF151B2B))){
    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
     Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
      Text("✧",color=Color(0xFFE9D49B)); Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)){Text(e.name,color=Color.White,fontWeight=FontWeight.Bold);Text(if(keys[e.id].isNullOrBlank())"API key not added" else "Key saved",style=MaterialTheme.typography.bodySmall,color=Color(0xFFBFC5D6))}
      TextButton({open=!open}){Text(if(open)"Close" else "Edit")}
      if(!e.preset) TextButton({entries=entries.filterNot{it.id==e.id};keys=keys-e.id}){Text("−",color=MaterialTheme.colorScheme.error)}
     }
     if(open){
      var ep by remember(e.id){mutableStateOf(e.endpoint)};var md by remember(e.id){mutableStateOf(e.model)};var ky by remember(e.id){mutableStateOf(keys[e.id].orEmpty())}
      OutlinedTextField(ep,{ep=it},Modifier.fillMaxWidth(),label={Text("HTTPS API endpoint")},singleLine=true)
      OutlinedTextField(md,{md=it},Modifier.fillMaxWidth(),label={Text("Model ID")},singleLine=true)
      OutlinedTextField(ky,{ky=it},Modifier.fillMaxWidth(),label={Text("API key")},singleLine=true,visualTransformation=PasswordVisualTransformation())
      Button({entries=entries.map{if(it.id==e.id)it.copy(endpoint=ep,model=md)else it};keys=keys+(e.id to ky);open=false},Modifier.fillMaxWidth()){Text("Apply details")}
     }
    }
   }
  }
  Card(Modifier.fillMaxWidth(),border=BorderStroke(1.dp,Color(0xFFB28CFF)),colors=CardDefaults.cardColors(containerColor=Color(0xFF171D2B))){
   Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text("+ Add custom API",fontWeight=FontWeight.Bold)
    OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),label={Text("Provider name")},singleLine=true)
    OutlinedTextField(endpoint,{endpoint=it},Modifier.fillMaxWidth(),label={Text("HTTPS endpoint")},singleLine=true)
    OutlinedTextField(model,{model=it},Modifier.fillMaxWidth(),label={Text("Model ID (optional)")},singleLine=true)
    OutlinedTextField(key,{key=it},Modifier.fillMaxWidth(),label={Text("API key")},singleLine=true,visualTransformation=PasswordVisualTransformation())
    Button(onClick={val id="custom_"+System.currentTimeMillis();entries=entries+ApiEntry(id,name.trim(),endpoint.trim(),model.trim());keys=keys+(id to key);name="";endpoint="";model="";key=""},enabled=name.isNotBlank()&&endpoint.startsWith("https://")&&key.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("＋ Add API")}
   }
  }
  Button(onClick={
   val arr=JSONArray();entries.forEach{arr.put(JSONObject().put("id",it.id).put("name",it.name).put("endpoint",it.endpoint).put("model",it.model))}
   val custom=JSONArray();entries.filterNot{it.preset}.forEach{custom.put(JSONObject().put("id",it.id).put("name",it.name).put("endpoint",it.endpoint).put("model",it.model))}
   vm.saveSettings(mapOf("api_provider_entries" to arr.toString(),"custom_api_entries" to custom.toString(),"api_auto_select" to auto.toString()),entries.associate{"api_key_${it.id}" to keys[it.id].orEmpty()})
  },enabled=loaded&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Save all API settings")}
  Text("Saved providers power Website Builder, Android App Builder, File Maker AI generation and MOD Studio. If one provider fails, the engine tries the next saved provider. OpenAI-compatible endpoint format is required for custom providers; Gemini uses its native API.",color=Color(0xFFE9D49B),style=MaterialTheme.typography.bodySmall)
  Status(vm)
 }
}
