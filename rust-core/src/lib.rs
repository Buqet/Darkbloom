use jni::objects::{JClass, JObject, JString};
use jni::sys::{jobjectArray, jstring};
use jni::JNIEnv;

fn value(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_org_darkbloom_keyboard_NativeEngine_suggest(mut env: JNIEnv, _class: JClass, context: JString, prefix: JString) -> jobjectArray {
    let _context = value(&mut env, &context);
    let p = value(&mut env, &prefix).to_lowercase();
    let words = dictionary().into_iter().filter(|w| w.starts_with(&p)).take(5).collect::<Vec<_>>();
    let cls = env.find_class("java/lang/String").unwrap();
    let arr = env.new_object_array(words.len() as i32, cls, JObject::null()).unwrap();
    for (i, word) in words.iter().enumerate() { let s = env.new_string(word).unwrap(); env.set_object_array_element(&arr, i as i32, s).unwrap(); }
    arr.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_org_darkbloom_keyboard_NativeEngine_correct(mut env: JNIEnv, _class: JClass, word: JString) -> jstring {
    let input = value(&mut env, &word);
    let fixed = match input.to_lowercase().as_str() { "превет" => "привет", "спосибо" => "спасибо", "здарова" => "здорово", _ => return word.into_raw() };
    env.new_string(fixed).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_org_darkbloom_keyboard_NativeEngine_transliterate(mut env: JNIEnv, _class: JClass, text: JString, target: JString) -> jstring {
    let input = value(&mut env, &text); let language = value(&mut env, &target);
    let out = if language == "latin" { to_latin(&input) } else { input };
    env.new_string(out).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_org_darkbloom_keyboard_NativeEngine_swipe(mut env: JNIEnv, _class: JClass, trace: JString) -> jstring {
    let _trace = value(&mut env, &trace);
    // Placeholder until trained lexicon + spatial decoder are integrated.
    std::ptr::null_mut()
}

fn dictionary() -> Vec<&'static str> { vec!["привет", "приветик", "привычка", "пришёл", "пришли", "как", "какой", "дела", "отлично", "спасибо", "сегодня"] }
fn to_latin(s: &str) -> String {
    s.chars().map(|c| match c.to_lowercase().next().unwrap_or(c) { 'а'=>"a",'б'=>"b",'в'=>"v",'г'=>"g",'д'=>"d",'е'=>"e",'ё'=>"yo",'ж'=>"zh",'з'=>"z",'и'=>"i",'й'=>"y",'к'=>"k",'л'=>"l",'м'=>"m",'н'=>"n",'о'=>"o",'п'=>"p",'р'=>"r",'с'=>"s",'т'=>"t",'у'=>"u",'ф'=>"f",'х'=>"kh",'ц'=>"ts",'ч'=>"ch",'ш'=>"sh",'щ'=>"shch",'ъ'=>"",'ы'=>"y",'ь'=>"",'э'=>"e",'ю'=>"yu",'я'=>"ya", _=>return c.to_string() }.to_string()).collect()
}
