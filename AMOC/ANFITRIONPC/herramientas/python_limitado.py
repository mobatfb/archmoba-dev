"""Intérprete de un subconjunto de Python. Los nodos no admitidos se rechazan.
No se compila ni se ejecuta el texto recibido como código del sistema.
"""
import ast
import json
import math
import operator
import re
import sys
from datetime import date, datetime, timedelta

OPS = {ast.Add:operator.add, ast.Sub:operator.sub, ast.Mult:operator.mul,
       ast.Div:operator.truediv, ast.FloorDiv:operator.floordiv, ast.Mod:operator.mod,
       ast.Pow:operator.pow}
MATH = {k:getattr(math,k) for k in ("sqrt","sin","cos","tan","log","log10","ceil","floor","radians","degrees")}
FUN = {"abs":abs, "round":round, "min":min, "max":max, "sum":sum, "len":len,
       "date":date, "datetime":datetime, "hoy":date.today, "ahora":datetime.now,
       "fecha":date.fromisoformat, "dias":timedelta, **MATH}


def interpretar(codigo):
    if type(codigo) is not str or not 1 <= len(codigo) <= 1400 or "\x00" in codigo:
        raise ValueError("Programa vacío o demasiado largo.")
    raiz = ast.parse(codigo.strip(), mode="exec")
    if len(raiz.body)>20 or sum(1 for _ in ast.walk(raiz))>240:
        raise ValueError("Programa demasiado complejo.")
    valores = {"pi":math.pi, "e":math.e}
    salida = []

    def valor(n):
        v = evaluar(n)
        if type(v) is int and v.bit_length()<=512:
            return v
        if type(v) is float and math.isfinite(v):
            return v
        if type(v) is str and len(v)<=280:
            return v
        if type(v) in (date,datetime,timedelta,list):
            return v
        raise ValueError("Tipo o magnitud fuera del límite.")

    def evaluar(n):
        if isinstance(n,ast.Constant):
            return n.value
        if isinstance(n,ast.Name) and n.id in valores:
            return valores[n.id]
        if isinstance(n,(ast.List,ast.Tuple)) and len(n.elts)<=48:
            nums=[valor(x) for x in n.elts]
            if all(type(x) in (float,int) for x in nums):
                return nums
        if isinstance(n,ast.UnaryOp) and type(n.op) in (ast.UAdd,ast.USub):
            v=valor(n.operand)
            if type(v) in (int,float):
                return -v if isinstance(n.op,ast.USub) else v
        if isinstance(n,ast.BinOp) and type(n.op) in OPS:
            a,b=valor(n.left),valor(n.right)
            if type(a) in (str,list) or type(b) in (str,list):
                raise ValueError("Operación no numérica.")
            if isinstance(n.op,ast.Pow) and (type(b) not in (float,int) or abs(b)>100):
                raise ValueError("Exponente fuera del límite.")
            return OPS[type(n.op)](a,b)
        if isinstance(n,ast.Attribute):
            if isinstance(n.value,ast.Name) and n.value.id=="math" and n.attr in ("pi","e"):
                return valores[n.attr]
            obj=valor(n.value)
            if type(obj) is timedelta and n.attr=="days":
                return obj.days
            if type(obj) in (date,datetime) and n.attr in ("year","month","day","hour","minute","second"):
                return getattr(obj,n.attr)
        if isinstance(n,ast.Call) and len(n.args)<=12 and not n.keywords:
            f=n.func
            args=[valor(x) for x in n.args]
            if isinstance(f,ast.Name) and f.id in FUN:
                if f.id=="round" and len(args)>1 and (type(args[1]) is not int or abs(args[1])>24):
                    raise ValueError("Precisión no admitida.")
                return FUN[f.id](*args)
            if isinstance(f,ast.Attribute):
                if isinstance(f.value,ast.Name):
                    modulo=f.value.id
                    if modulo=="math" and f.attr in MATH:
                        return MATH[f.attr](*args)
                    permitidas={("datetime","now"):datetime.now,("date","today"):date.today,
                                ("date","fromisoformat"):date.fromisoformat}
                    if (modulo,f.attr) in permitidas:
                        return permitidas[modulo,f.attr](*args)
                obj=valor(f.value)
                if type(obj) in (date,datetime):
                    if f.attr=="date" and type(obj) is datetime and not args:
                        return obj.date()
                    if f.attr=="isoformat" and not args:
                        return obj.isoformat()
                    if f.attr=="strftime" and len(args)==1 and type(args[0]) is str and re.fullmatch(r"(?:%[YymdHMS]|[ T:/.-]){1,40}",args[0]):
                        return obj.strftime(args[0])
        raise ValueError("Usa solo expresiones matemáticas, asignaciones, fechas y print.")

    for s in raiz.body:
        # Se reconoce la notación usual de fecha y matemáticas. No se cargan módulos del usuario.
        if isinstance(s,ast.ImportFrom) and not s.level and s.module=="datetime" and all(
                a.name in ("date","datetime") and not a.asname for a in s.names):
            continue
        if isinstance(s,ast.Import) and all(a.name=="math" and not a.asname for a in s.names):
            continue
        if isinstance(s,ast.Assign) and len(s.targets)==1 and isinstance(s.targets[0],ast.Name):
            nombre=s.targets[0].id
            if not re.fullmatch("[A-Za-z][A-Za-z0-9_]{0,31}",nombre) or nombre in FUN or nombre in ("math","print","pi","e"):
                raise ValueError("Nombre de variable no permitido.")
            valores[nombre]=valor(s.value)
        elif isinstance(s,ast.Expr):
            x=s.value
            if isinstance(x,ast.Call) and isinstance(x.func,ast.Name) and x.func.id=="print" and not x.keywords and 1<=len(x.args)<=6:
                salida.append(" ".join(str(valor(a)) for a in x.args))
            else:
                salida.append(str(valor(x)))
        else:
            raise ValueError("Instrucción no permitida.")
    if not salida and "resultado" in valores:
        salida.append(str(valores["resultado"]))
    texto="\n".join(salida)
    if not texto or len(texto)>800:
        raise ValueError("Usa print para mostrar un resultado breve.")
    return texto


if __name__=="__main__":
    try:
        result={"resultado":interpretar(json.loads(sys.stdin.buffer.read(10000)))}
    except (SyntaxError, ValueError, ArithmeticError, TypeError, AttributeError, RecursionError) as exc:
        result={"error":str(exc)[:140] if type(exc) is ValueError else "Revisa sintaxis, fechas y operandos."}
    sys.stdout.buffer.write(json.dumps(result,ensure_ascii=True).encode("ascii"))
