% Hechos de prueba (formato idéntico al que exportará Java).
% Se usa solo para probar las reglas de prolog/halley.pl antes de la integración.

persona('JS-01','Tomás Okafor','Jefe de estación',101).
persona('DV-02','Daniel Vidal','Médico',102).
persona('MR-03','Marta Ruiz','Ingeniera eléctrica',103).
persona('LP-04','Lucas Petrov','Radiooperador',104).
persona('AK-05','Aiko Kimura','Bióloga',105).
persona('IV-07','Irene Valcárcel','Glacióloga',106).

acceso('JS-01','P2',101). acceso('JS-01','P3',101). acceso('JS-01','P4',101).
acceso('JS-01','P5',101). acceso('JS-01','P7',101). acceso('JS-01','P8',101).
acceso('DV-02','P2',102). acceso('DV-02','P3',102).
acceso('MR-03','P2',103). acceso('MR-03','P4',103). acceso('MR-03','P5',103). acceso('MR-03','P7',103).
acceso('LP-04','P2',104). acceso('LP-04','P5',104). acceso('LP-04','P7',104).
acceso('AK-05','P2',105). acceso('AK-05','P3',105).
acceso('IV-07','P2',106). acceso('IV-07','P3',106). acceso('IV-07','P4',106).

puerta('P1','COM','DOR','no',201).
puerta('P2','DOR','LAB-A','si',202).
puerta('P3','LAB-A','LAB-B','si',203).
puerta('P4','LAB-B','GEN','si',204).
puerta('P5','GEN','RAD','si',205).
puerta('P6','RAD','COM','no',206).
puerta('P7','GEN','ALM','si',207).
puerta('P8','ALM','EXT','si',208).

tarjeta_uso(301,'2041-06-14T00:12:04','IV-07','P2','DOR','LAB-A','OK').
tarjeta_uso(302,'2041-06-14T00:30:41','IV-07','P3','LAB-A','LAB-B','OK').
tarjeta_uso(303,'2041-06-14T01:08:15','MR-03','P5','RAD','GEN','OK').
tarjeta_uso(304,'2041-06-14T01:20:33','IV-07','P4','LAB-B','GEN','OK').
tarjeta_uso(305,'2041-06-14T01:35:02','MR-03','P5','GEN','RAD','OK').
tarjeta_uso(306,'2041-06-14T01:39:47','LP-04','P7','GEN','ALM','OK').
tarjeta_uso(307,'2041-06-14T02:18:10','DV-02','P2','DOR','LAB-A','OK').
tarjeta_uso(308,'2041-06-14T02:22:36','DV-02','P3','LAB-A','LAB-B','OK').
tarjeta_uso(309,'2041-06-14T02:30:12','AK-05','P2','DOR','LAB-A','OK').
tarjeta_uso(310,'2041-06-14T02:40:05','DV-02','P4','LAB-B','GEN','DENEGADO').
tarjeta_uso(311,'2041-06-14T02:41:20','DV-02','P3','LAB-B','LAB-A','OK').

presencia(401,'2041-06-14T01:30:00','COM',1).
presencia(402,'2041-06-14T01:30:00','DOR',2).
presencia(403,'2041-06-14T01:30:00','LAB-A',0).
presencia(404,'2041-06-14T01:30:00','LAB-B',0).
presencia(405,'2041-06-14T01:30:00','GEN',2).
presencia(406,'2041-06-14T01:30:00','RAD',1).
presencia(407,'2041-06-14T01:30:00','ALM',0).
presencia(408,'2041-06-14T02:20:00','COM',1).
presencia(409,'2041-06-14T02:20:00','DOR',1).
presencia(410,'2041-06-14T02:20:00','LAB-A',1).
presencia(411,'2041-06-14T02:20:00','LAB-B',0).
presencia(412,'2041-06-14T02:20:00','GEN',0).
presencia(413,'2041-06-14T02:20:00','RAD',2).
presencia(414,'2041-06-14T02:20:00','ALM',0).

testimonio(501,'2041-06-14T00:52:00','IV-07','LAB-B','LP-04').
testimonio(502,'2041-06-14T01:28:00','DV-02','DOR','DV-02').
testimonio(503,'2041-06-14T02:00:00','LP-04','RAD','LP-04').
testimonio(504,'2041-06-14T02:24:00','IV-07','GEN','MR-03').

corte(601,'2041-06-14T01:40:00',602,'2041-06-14T02:15:00').

evidencia(101,'personal.csv:2','JS-01 Tomás Okafor, Jefe de estación').
evidencia(102,'personal.csv:3','DV-02 Daniel Vidal, Médico').
evidencia(103,'personal.csv:4','MR-03 Marta Ruiz, Ingeniera eléctrica').
evidencia(104,'personal.csv:5','LP-04 Lucas Petrov, Radiooperador').
evidencia(105,'personal.csv:6','AK-05 Aiko Kimura, Bióloga').
evidencia(106,'personal.csv:7','IV-07 Irene Valcárcel, Glacióloga').
evidencia(201,'estacion.csv:2','P1 COM-DOR sin lector').
evidencia(202,'estacion.csv:3','P2 DOR-LAB-A con lector').
evidencia(203,'estacion.csv:4','P3 LAB-A-LAB-B con lector').
evidencia(204,'estacion.csv:5','P4 LAB-B-GEN con lector').
evidencia(205,'estacion.csv:6','P5 GEN-RAD con lector').
evidencia(206,'estacion.csv:7','P6 RAD-COM sin lector').
evidencia(207,'estacion.csv:8','P7 GEN-ALM con lector').
evidencia(208,'estacion.csv:9','P8 ALM-EXT con lector').
evidencia(301,'tarjetas.csv:2','IV-07 P2 DOR->LAB-A OK').
evidencia(302,'tarjetas.csv:3','IV-07 P3 LAB-A->LAB-B OK').
evidencia(303,'tarjetas.csv:4','MR-03 P5 RAD->GEN OK').
evidencia(304,'tarjetas.csv:5','IV-07 P4 LAB-B->GEN OK').
evidencia(305,'tarjetas.csv:7','MR-03 P5 GEN->RAD OK').
evidencia(306,'tarjetas.csv:9','LP-04 P7 GEN->ALM OK').
evidencia(307,'tarjetas.csv:10','DV-02 P2 DOR->LAB-A OK').
evidencia(308,'tarjetas.csv:11','DV-02 P3 LAB-A->LAB-B OK').
evidencia(309,'tarjetas.csv:12','AK-05 P2 DOR->LAB-A OK').
evidencia(310,'tarjetas.csv:13','DV-02 P4 LAB-B->GEN DENEGADO').
evidencia(311,'tarjetas.csv:14','DV-02 P3 LAB-B->LAB-A OK').
evidencia(401,'presencia.csv:2','01:30 COM 1').
evidencia(402,'presencia.csv:3','01:30 DOR 2').
evidencia(403,'presencia.csv:4','01:30 LAB-A 0').
evidencia(404,'presencia.csv:5','01:30 LAB-B 0').
evidencia(405,'presencia.csv:6','01:30 GEN 2').
evidencia(406,'presencia.csv:7','01:30 RAD 1').
evidencia(407,'presencia.csv:8','01:30 ALM 0').
evidencia(408,'presencia.csv:10','02:20 COM 1').
evidencia(409,'presencia.csv:11','02:20 DOR 1').
evidencia(410,'presencia.csv:12','02:20 LAB-A 1').
evidencia(411,'presencia.csv:13','02:20 LAB-B 0').
evidencia(412,'presencia.csv:14','02:20 GEN 0').
evidencia(413,'presencia.csv:15','02:20 RAD 2').
evidencia(414,'presencia.csv:16','02:20 ALM 0').
evidencia(501,'radio.txt:2','Petrov: la doctora sigue en el B').
evidencia(502,'radio.txt:4','Vidal: voy para dormitorios').
evidencia(503,'radio.txt:6','Petrov: aquí en radio').
evidencia(504,'radio.txt:8','Marta: la dejé en generadores').
evidencia(601,'energia.json:5','corte de energía').
evidencia(602,'energia.json:6','restablecido').
