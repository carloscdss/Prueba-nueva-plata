// openplc/st_files/PIC_283_split.st — Lazo split-range D-2502 (HDT-2500, lámina 2500-1-50-0004)
// En modo 0 (Normal): PIC-283A recircula H2 hacia D-2506 / G-2510A/B.
// En modo 1 (Regeneración): PIC-283B purga a cabezal de mechurrio 24" HP-31X (car-seal open).

FUNCTION_BLOCK PIC_283_split
VAR_INPUT
  PT_283 : REAL;  (* Presión tambor flash D-2502, psig *)
  SP     : REAL;  (* Setpoint operacional, ej. 480.0 psig *)
  mode   : INT;   (* 0 = NORMAL, 1 = REGENERACION *)
END_VAR
VAR_OUTPUT
  OP_A   : REAL;  (* Salida válvula PIC-283A reciclo H2, 0..100 % *)
  OP_B   : REAL;  (* Salida válvula PIC-283B purga antorcha, 0..100 % *)
END_VAR
VAR
  pid    : PID;
END_VAR

pid(CYCLE:=T#1s, PV:=PT_283, SP:=SP, KP:=0.8, TI:=T#30s, TD:=T#5s);

IF mode = 0 THEN
  OP_A := LIMIT(0.0, pid.OUT, 100.0);
  OP_B := 0.0;
ELSE
  OP_A := 0.0;
  OP_B := LIMIT(0.0, pid.OUT, 100.0);
END_IF;
END_FUNCTION_BLOCK
