var subject = "行政许可数据归集校验";
// var log = new org.pentaho.di.core.logging.LogChannel(subject);
var error = '';
var cqzt = 1; // 1为有效，2为无效 [cite: 6]

// ==========================================
// 一、 工具函数区 (包含底层清洗与校验)
// ==========================================

// 1. 安全获取字符串
function getSafeStr(field) {
    if (field == null || field.getString() == null) return "";
    return "" + field.getString();
}

// 2. 字符全角转半角 (满足文档清洗要求) [cite: 20, 21, 22]
function toCDB(str) {
    var tmp = "";
    for (var i = 0; i < str.length; i++) {
        if (str.charCodeAt(i) == 12288) { 
            tmp += String.fromCharCode(32);
        } else if (str.charCodeAt(i) > 65280 && str.charCodeAt(i) < 65375) {
            tmp += String.fromCharCode(str.charCodeAt(i) - 65248);
        } else {
            tmp += String.fromCharCode(str.charCodeAt(i));
        }
    }
    return tmp;
}

// 3. 通用字符长度判定 (大于一个汉字或大于三个字符) [cite: 3]
function checkLengthRule(str) {
    if (!str) return false;
    var isChinese = /[\u4e00-\u9fa5]/.test(str);
    if (isChinese && str.length > 1) return true;
    if (!isChinese && str.length > 3) return true;
    return false;
}

// 4. 清洗函数：针对 相对人名称 [cite: 20]
function cleanMC(str) {
    if (!str) return "";
    var s = str.replace(/[\r\n]/g, ""); // 去掉回车换行
    s = s.replace(/[?？]/g, "");         // 去掉所有问号
    s = toCDB(s);                        // 全角替换为半角
    return s.trim();                     // 去首尾空格
}

// 5. 清洗函数：针对 决定文书号 [cite: 21]
function cleanWsh(str) {
    if (!str) return "";
    var s = str.replace(/[\r\n]/g, "");
    s = s.replace(/[?？]/g, "");
    s = s.replace(/\s| /g, "");          // 去空格，去掉不间断空格
    s = toCDB(s);
    s = s.replace(/【|\[/g, "﹝").replace(/】|\]/g, "﹞"); // 替换各类括号
    return s.toUpperCase();              // 小写转大写
}

// 6. 清洗函数：针对 代码类字段 [cite: 22]
function cleanCode(str) {
    if (!str) return "";
    var s = str.replace(/\s/g, ""); // 去空格
    return toCDB(s);                // 全角转半角
}

// ==========================================
// 二、 字段获取与前置清洗阶段
// ==========================================

// 获取原始值
var raw_mc = getSafeStr(XK_XDR_MC);
var raw_lb = getSafeStr(XK_XDR_LB);
var raw_shxym = getSafeStr(XK_XDR_SHXYM);
var raw_gszc = getSafeStr(XK_XDR_GSZC);
var raw_zzjg = getSafeStr(XK_XDR_ZZJG);
var raw_swdj = getSafeStr(XK_XDR_SWDJ);
var raw_sydw = getSafeStr(XK_XDR_SYDW);
var raw_shzz = getSafeStr(XK_XDR_SHZZ);

var raw_frdb = getSafeStr(XK_FRDB);
var raw_frzjlx = getSafeStr(XK_FR_ZJLX);
var raw_frzjhm = getSafeStr(XK_FR_ZJHM);

var raw_zjlx = getSafeStr(XK_XDR_ZJLX);
var raw_zjhm = getSafeStr(XK_XDR_ZJHM);

var raw_xkws = getSafeStr(XK_XKWS);
var raw_wsh = getSafeStr(XK_WSH);
var raw_xklb = getSafeStr(XK_XKLB);
var raw_nr = getSafeStr(XK_NR);
var raw_xkjg = getSafeStr(XK_XKJG);
var raw_xkjgdm = getSafeStr(XK_XKJGDM);
var raw_zt = getSafeStr(XK_ZT);
var raw_lydw = getSafeStr(XK_LYDW);
var raw_lydwdm = getSafeStr(XK_LYDWDM);

// 依据附件2执行自动清洗 [cite: 19]
var mc = cleanMC(raw_mc); // [cite: 20]
var lb = raw_lb.trim();
var shxym = cleanCode(raw_shxym); // [cite: 22]
var gszc = cleanCode(raw_gszc);
var zzjg = cleanCode(raw_zzjg);
var swdj = cleanCode(raw_swdj);
var sydw = cleanCode(raw_sydw);
var shzz = cleanCode(raw_shzz);

var frdb = cleanMC(raw_frdb); 
var fr_zjlx = raw_frzjlx.trim();
// 证件号码：最后一位小写字母x转变为大写字母X [cite: 23]
var fr_zjhm = cleanCode(raw_frzjhm).replace(/x$/, "X");

var zjlx = raw_zjlx.trim();
var zjhm = cleanCode(raw_zjhm).replace(/x$/, "X"); // [cite: 23]

var wsh = cleanWsh(raw_wsh); // [cite: 21]
var xkjgdm = cleanCode(raw_xkjgdm); // [cite: 22]
var lydwdm = cleanCode(raw_lydwdm); // [cite: 22]


// ==========================================
// 三、 核心校验逻辑
// ==========================================

// 1. 行政相对人名称校验 [cite: 3]
if (mc == "") {
    error += "行政相对人名称必填;"; cqzt = 2;
} else if (/^(test)$/i.test(mc) || /null/i.test(mc)) {
    error += "行政相对人名称不得为test或包含null;"; cqzt = 2;
} else if (!checkLengthRule(mc)) {
    error += "行政相对人名称长度必须大于一个汉字或大于三个字符;"; cqzt = 2;
}

// 2. 行政相对人类别校验 [cite: 3]
if (lb == "") {
    error += "行政相对人类别必填;"; cqzt = 2;
} else if (lb != "法人及非法人组织" && lb != "自然人" && lb != "个体工商户") {
    error += "行政相对人类别字典表不匹配;"; cqzt = 2;
}

// 3. 关联主体类别校验网 (核心联动)
if (lb == "法人及非法人组织" || lb == "个体工商户") {
    
    // 统一社会信用代码 [cite: 3]
    if (lb == "法人及非法人组织" && shxym == "") {
        error += "法人统一社会信用代码必填;"; cqzt = 2;
    } else if (lb == "个体工商户" && shxym == "") {
        error += "个体工商户统一社会信用代码必填;"; cqzt = 2;
    } else if (shxym != "" && shxym != "00000000000000000X" && !CheckSocialCreditCode(shxym)) {
        error += "统一社会信用代码格式有误;"; cqzt = 2;
    }

    // 工商注册号联动 [cite: 3]
    if (shxym == "00000000000000000X" && gszc == "") {
        error += "无信用代码时工商注册号必填;"; cqzt = 2;
    }

    // 自然人证件强排斥 [cite: 5]
    if (zjlx != "") {
        error += "非自然人主体的证件类型必须为空;"; cqzt = 2;
    }

    // 法定代表人校验 [cite: 4]
    if (frdb != "") {
        if (/\*|null|test/i.test(frdb)) {
            error += "法定代表人不得包含*或null或test;"; cqzt = 2;
        } else if (!checkLengthRule(frdb)) {
            error += "法定代表人长度必须大于一个汉字或大于三个字符;"; cqzt = 2;
        }
    }
    
    // 法人证件类型与号码联动 [cite: 4, 5]
    if (fr_zjlx != "" && fr_zjhm == "") {
        error += "法定代表人证件类型填写后，证件号码必填;"; cqzt = 2;
    } else if (fr_zjlx == "" && fr_zjhm != "") {
        error += "法定代表人为空时，证件号码必须为空;"; cqzt = 2;
    }
    if (fr_zjlx == "身份证" && !checkIdNumberValid(fr_zjhm)) {
        error += "法定代表人身份证校验失败;"; cqzt = 2;
    }

} else if (lb == "自然人") {
    
    // 强排斥企业字段 [cite: 3, 4]
    if (shxym != "" || gszc != "" || zzjg != "" || swdj != "" || sydw != "" || shzz != "") {
        error += "自然人数据必须清空信用代码、工商号、组织机构等企业代码;"; cqzt = 2;
    }
    if (frdb != "" || fr_zjlx != "" || fr_zjhm != "") {
        error += "自然人必须清空法定代表人相关信息;"; cqzt = 2;
    }

    // 证件必填校验 [cite: 5]
    if (zjlx == "") {
        error += "自然人证件类型必填;"; cqzt = 2;
    } else if (!/^(身份证|护照号|港澳居民来往内地通行证|台湾居民来往大陆通行证|外国人永久居留身份证|其他-.*)$/.test(zjlx)) {
        error += "自然人证件类型字典值有误;"; cqzt = 2;
    }
    
    if (zjlx != "" && zjhm == "") {
        error += "自然人证件号码必填;"; cqzt = 2;
    } else if (zjlx == "身份证" && !checkIdNumberValid(zjhm)) {
        error += "自然人身份证号规则校验失败;"; cqzt = 2;
    }
}

// 4. 决定文书与许可内容校验 [cite: 5, 6]
if (raw_xkws == "") { error += "行政许可决定文书名称必填;"; cqzt = 2; }

if (wsh == "") {
    error += "行政许可决定文书号必填;"; cqzt = 2;
} else if (/\*|null|test/i.test(wsh)) {
    error += "行政许可决定文书号不得包含*或null或test;"; cqzt = 2;
}

if (raw_xklb == "") {
    error += "许可类别必填;"; cqzt = 2;
} else if (!/^(普通|特许|认可|核准|登记|其他-.*)$/.test(raw_xklb)) {
    error += "许可类别字典值有误;"; cqzt = 2;
}

if (raw_nr == "") { error += "许可内容必填;"; cqzt = 2; }


// 5. 日期严格比对逻辑 (需大于1949/10/01，不超当前，有效至需大于有效自) [cite: 6]
var baseDateStr = "1949/10/01";
var longTermDateStr = "2099/12/31";
var baseDate = new Date(baseDateStr).getTime();
var now = new Date().getTime();

if (XK_JDRQ.getDate() == null) {
    error += "许可决定日期必填;"; cqzt = 2;
} else {
    var jdrq = XK_JDRQ.getDate().getTime();
    if (jdrq <= baseDate || jdrq > now) {
        error += "许可决定日期不可超当前且需大于1949/10/01;"; cqzt = 2;
    }
}

if (XK_YXQZ.getDate() == null) {
    error += "有效期自必填;"; cqzt = 2;
} else {
    var yxqz = XK_YXQZ.getDate().getTime();
    if (yxqz <= baseDate) {
        error += "有效期自需大于1949/10/01;"; cqzt = 2;
    }
    
    if (XK_YXQZI.getDate() == null) {
        error += "有效期至必填;"; cqzt = 2;
    } else {
        var yxqzi = XK_YXQZI.getDate().getTime();
        var isLongTerm = dateFormat(new Date(yxqzi)) == longTermDateStr; // [cite: 6]
        
        if (!isLongTerm) {
            if (yxqzi < yxqz || yxqzi <= baseDate) {
                error += "有效期至不可小于有效期自，且需大于1949/10/01;"; cqzt = 2;
            }
        }
    }
}

// 6. 其他机构代码类校验 [cite: 6]
if (raw_xkjg == "") { error += "许可机关必填;"; cqzt = 2; }
if (xkjgdm == "") { error += "许可机关统一社会信用代码必填;"; cqzt = 2; } 
// 备注：如果为空文档说入确认库，可不直接标为错误，视业务定，此处依“1.必填”标错 [cite: 6]

if (raw_zt == "") {
    error += "当前状态必填;"; cqzt = 2;
} else if (raw_zt != "1" && raw_zt != "2") {
    error += "当前状态字典值必须为1或2;"; cqzt = 2;
}

if (raw_lydw == "") { error += "数据来源单位必填;"; cqzt = 2; }
if (lydwdm == "") { error += "数据来源单位社会信用代码必填;"; cqzt = 2; }

// ==========================================
// 四、 状态输出及辅助底层函数
// ==========================================

// 将处理结果赋给下一流程
// row.errorMsg = error;
// row.cqzt = cqzt;


// --- 统一社会信用代码校验 ---
function CheckSocialCreditCode(Code) {
    var cStr = "" + Code;
    if (cStr.length != 18) return false;
    var str = '0123456789ABCDEFGHJKLMNPQRTUWXY';
    var total = 0;
    var weightedfactors = [1, 3, 9, 27, 19, 26, 16, 17, 20, 29, 25, 13, 8, 24, 10, 30, 28];
    for (var i = 0; i < 17; i++) {
        var index = str.indexOf(cStr.charAt(i));
        if (index == -1) return false;
        total += index * weightedfactors[i];
    }
    var logiccheckcode = (31 - total % 31) % 31;
    return str.split('')[logiccheckcode] == cStr.charAt(17);
}

// --- 日期格式化 ---
function dateFormat(date) {
    var mm = date.getMonth() + 1;
    var dd = date.getDate();
    return date.getFullYear() + '/' + (mm < 10 ? '0' + mm : mm) + '/' + (dd < 10 ? '0' + dd : dd);
}

// --- 身份证号码严格校验 ---
function checkIdNumberValid(idcard){
    var num = "" + idcard;
    num = num.toUpperCase();
    var len = num.length;
    if(len == 0) return true;

    if (!(/(^\d{15}$)|(^\d{17}([0-9]|X)$)/.test(num))) return false;

    var aCity = {11:"北京",12:"天津",13:"河北",14:"山西",15:"内蒙古",21:"辽宁",22:"吉林",23:"黑龙江",31:"上海",
                 32:"江苏",33:"浙江",34:"安徽",35:"福建",36:"江西",37:"山东",41:"河南",42:"湖北",43:"湖南",
                 44:"广东",45:"广西",46:"海南",50:"重庆",51:"四川",52:"贵州",53:"云南",54:"西藏",61:"陕西",
                 62:"甘肃",63:"青海",64:"宁夏",65:"新疆",71:"台湾",81:"香港",82:"澳门",91:"国外"};

    if(aCity[parseInt(num.substr(0,2))] == null) return false;

    if (len == 15){
        var re = /^(\d{6})(\d{2})(\d{2})(\d{2})(\d{3})$/;
        var arrSplit = num.match(re);
        var dtmBirth = new Date('19' + arrSplit[2] + '/' + arrSplit[3] + '/' + arrSplit[4]);
        var bGoodDay = (dtmBirth.getYear() == Number(arrSplit[2])) && ((dtmBirth.getMonth() + 1) == Number(arrSplit[3])) && (dtmBirth.getDate() == Number(arrSplit[4]));  
        if (!bGoodDay) return false;
    }
    
    if (len == 18){
        var re = /^(\d{6})(\d{4})(\d{2})(\d{2})(\d{3})([0-9]|X)$/;
        var arrSplit = num.match(re);
        var dtmBirth = new Date(arrSplit[2] + '/' + arrSplit[3] + '/' + arrSplit[4]);
        var bGoodDay = (dtmBirth.getFullYear() == Number(arrSplit[2])) && ((dtmBirth.getMonth() + 1) == Number(arrSplit[3])) && (dtmBirth.getDate() == Number(arrSplit[4]));
        if (!bGoodDay){
            return false;
        } else {
            var arrInt = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2];
            var arrCh = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'];
            var nTemp = 0;
            for(var i = 0; i < 17; i ++){
                nTemp += num.substr(i, 1) * arrInt[i];
            }
            if (arrCh[nTemp % 11] != num.substr(17, 1)){
                return false;
            }
        }
    }
    return true;
}